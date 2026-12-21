//! The phone's secrets: the DeepL API key and progress sync's logins.
//!
//! `settings.json` is backed up, so they have a file of their own in a folder
//! that never is (Android's `noBackupFilesDir`). Rust reads and writes that
//! file and Kotlin's [`SecretCipher`] seals its bytes with a key that stays in
//! the Android Keystore. A file that is missing or can't be opened (a restored
//! or new phone, a lost key) means signed out.
//!
//! A login's username is saved with its key: one write replaces a whole login,
//! so a failed one leaves the old login working. The server's address and
//! preset stay in the settings.
//!
//! The Keystore and the disk are slow, so [`Credentials`] works on its own
//! thread and answers through `drain`. [`SecretStore`] is the blocking part,
//! which progress sync's thread also uses to save a Readest login. The UI
//! never gets a secret back, only which DeepL plan a saved key is for.

#[cfg(test)]
mod tests;

use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};

use anyhow::{Context, anyhow};
use serde::{Deserialize, Serialize};
use verso_core::lock::MutexExt;
use verso_core::online::translate::{DeepLTier as CoreTier, KeyError, deepl_tier, parse_deepl_key};
use verso_core::store::atomic_bytes;
use verso_core::sync::config::ReadestLogin;

use crate::bridge::{self, Bridge, Waker};
use crate::error::MobileError;
use crate::jobs::JobWorker;
use crate::settings::SavedSettings;

const FILE_NAME: &str = "secrets.bin";

/// Seals the secrets file with a key the platform keeps. Both calls may block
/// and come only from worker threads. None when it failed; the platform logs
/// why.
#[uniffi::export(rust, foreign)]
pub trait SecretCipher: Send + Sync {
    fn encrypt(&self, plain: Vec<u8>) -> Option<Vec<u8>>;
    /// None also when the key is gone or the bytes aren't its own.
    fn decrypt(&self, sealed: Vec<u8>) -> Option<Vec<u8>>;
}

/// Everything in the secrets file. No `Debug`, so it can't reach a log.
#[derive(Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub(crate) struct Secrets {
    pub deepl_key: Option<String>,
    pub sync: SyncLogins,
}

/// Progress sync's logins: the login fields of the core's sync config.
#[derive(Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub(crate) struct SyncLogins {
    pub username: String,
    pub key: String,
    pub readest: ReadestLogin,
}

impl Secrets {
    pub(crate) fn is_empty(&self) -> bool {
        *self == Self::default()
    }
}

#[derive(Default)]
struct Held {
    secrets: Secrets,
    /// `secrets` is what the file holds. False before the first load and
    /// after one that failed, so a later save tries to read it again first.
    in_step: bool,
}

/// The secrets file and what it holds. Its calls block, except [`Self::get`].
pub(crate) struct SecretStore {
    path: PathBuf,
    cipher: Arc<dyn SecretCipher>,
    settings: Arc<SavedSettings>,
    held: Mutex<Held>,
    /// Held across a load or save; `held` only to look or swap.
    write: Mutex<()>,
}

impl SecretStore {
    pub(crate) fn new(dir: PathBuf, cipher: Arc<dyn SecretCipher>, settings: Arc<SavedSettings>) -> Self {
        Self { path: dir.join(FILE_NAME), cipher, settings, held: Mutex::default(), write: Mutex::new(()) }
    }

    pub(crate) fn get(&self) -> Secrets {
        self.held.lock_unpoisoned().secrets.clone()
    }

    pub(crate) fn load(&self) {
        let _write = self.write.lock_unpoisoned();
        self.load_locked();
    }

    /// Reads the file, or moves the secrets an older version kept in the
    /// settings. They leave the settings only once the file has them, and a
    /// readable file always wins over them: what is still there then is a
    /// leftover of an interrupted move.
    fn load_locked(&self) {
        let stored = self.read();
        if let Ok(Some(secrets)) = stored {
            self.hold(secrets, true);
            self.settings.forget_secrets();
            return;
        }
        let readable = stored.is_ok();
        if let Err(e) = stored {
            log::warn!("reading the saved logins, starting signed out: {e:#}");
        }
        match self.settings.old_secrets() {
            Ok(old) if old.is_empty() => {
                self.hold(old, readable);
                self.settings.forget_secrets();
            }
            Ok(old) => match self.write(&old) {
                Ok(()) => {
                    self.hold(old, true);
                    self.settings.forget_secrets();
                    log::info!("moved the saved logins out of the settings");
                }
                Err(e) => {
                    log::error!("moving the saved logins out of the settings: {e:#}");
                    self.hold(old, false);
                }
            },
            Err(e) => {
                log::error!("looking for logins in the settings: {e:#}");
                self.hold(Secrets::default(), false);
            }
        }
    }

    /// Changes the secrets once the file has the change; when that fails, the
    /// old ones stay in use.
    pub(crate) fn update(&self, edit: impl FnOnce(&mut Secrets)) -> anyhow::Result<()> {
        let _write = self.write.lock_unpoisoned();
        if !self.held.lock_unpoisoned().in_step {
            self.load_locked();
        }
        let mut secrets = self.get();
        edit(&mut secrets);
        self.write(&secrets)?;
        self.hold(secrets, true);
        self.settings.forget_secrets();
        Ok(())
    }

    /// Saves Readest's login, or clears it when it is empty, for progress
    /// sync's thread. False when it couldn't be saved.
    pub(crate) fn save_readest_login(&self, login: ReadestLogin) -> bool {
        let saved = self.update(|secrets| secrets.sync.readest = login);
        if let Err(e) = &saved {
            log::error!("saving the Readest login: {e:#}");
        }
        saved.is_ok()
    }

    fn hold(&self, secrets: Secrets, in_step: bool) {
        let logins = secrets.sync.clone();
        *self.held.lock_unpoisoned() = Held { secrets, in_step };
        self.settings.set_logins(logins);
    }

    fn read(&self) -> anyhow::Result<Option<Secrets>> {
        let sealed = match std::fs::read(&self.path) {
            Ok(sealed) => sealed,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(e.into()),
        };
        let plain = self.cipher.decrypt(sealed).context("the file can't be decrypted")?;
        // serde's message can quote the text it stopped at.
        serde_json::from_slice(&plain).map(Some).map_err(|_| anyhow!("the file's contents are damaged"))
    }

    fn write(&self, secrets: &Secrets) -> anyhow::Result<()> {
        let sealed = self.cipher.encrypt(serde_json::to_vec(secrets)?).context("encrypting failed")?;
        atomic_bytes(&self.path, &sealed)
    }
}

/// Which DeepL plan a key is for.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum DeepLTier {
    Free,
    Pro,
}

impl From<CoreTier> for DeepLTier {
    fn from(tier: CoreTier) -> Self {
        match tier {
            CoreTier::Free => Self::Free,
            CoreTier::Pro => Self::Pro,
        }
    }
}

/// Why a DeepL key wasn't taken.
#[derive(Clone, Copy, Debug, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum DeepLKeyError {
    #[error("no key")]
    Empty,
    #[error("key too long")]
    TooLong,
    #[error("not a key")]
    Invalid,
    #[error("credentials not available")]
    Unavailable,
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum CredentialsEvent {
    /// The saved secrets were read. `deepl` is the saved key's plan, None
    /// without a key.
    Loaded {
        deepl: Option<DeepLTier>,
    },
    /// A change was saved, or not (`saved`): then the old key stays.
    DeepL {
        request_id: u64,
        saved: bool,
        deepl: Option<DeepLTier>,
    },
    WorkerGone,
}

enum Job {
    #[cfg(test)]
    Die,
    Load,
    DeepL {
        request_id: u64,
        key: Option<String>,
    },
}

/// The app's saved secrets, as the UI may change them.
#[derive(uniffi::Object)]
pub struct Credentials {
    bridge: Arc<Bridge<CredentialsEvent>>,
    jobs: JobWorker<Job>,
    next_request: AtomicU64,
    closed: AtomicBool,
}

impl Credentials {
    /// Starts the thread and loads the secrets on it; `Loaded` follows.
    pub(crate) fn open(store: Arc<SecretStore>, waker: Arc<dyn Waker>) -> Result<Arc<Self>, MobileError> {
        let bridge = Arc::new(Bridge::new(waker));
        let events = bridge.clone();
        let jobs = JobWorker::spawn("verso-mobile-secrets", bridge.clone(), CredentialsEvent::WorkerGone, move |job| {
            let deepl = || store.get().deepl_key.as_deref().map(|key| deepl_tier(key).into());
            match job {
                #[cfg(test)]
                Job::Die => panic!("credentials thread killed by a test"),
                Job::Load => {
                    store.load();
                    events.post_always(CredentialsEvent::Loaded { deepl: deepl() });
                }
                Job::DeepL { request_id, key } => {
                    let saved = store.update(|secrets| secrets.deepl_key = key);
                    if let Err(e) = &saved {
                        log::error!("saving the DeepL key: {e:#}");
                    }
                    events.post_always(CredentialsEvent::DeepL { request_id, saved: saved.is_ok(), deepl: deepl() });
                }
            }
        })
        .map_err(|e| MobileError::Io { message: format!("starting the credentials thread: {e}") })?;
        jobs.send(Job::Load)?;
        Ok(Arc::new(Self { bridge, jobs, next_request: AtomicU64::new(0), closed: AtomicBool::new(false) }))
    }

    fn guarded<T>(&self, what: &str, f: impl FnOnce() -> Result<T, MobileError>) -> Result<T, MobileError> {
        if self.closed.load(Ordering::SeqCst) {
            return Err(MobileError::Closed);
        }
        let result = bridge::call(what, f);
        // A dead job thread never recovers, so the app opens a fresh object.
        if matches!(result, Err(MobileError::Panicked { .. } | MobileError::WorkerGone)) {
            self.closed.store(true, Ordering::SeqCst);
        }
        result
    }

    fn change_deepl_key(&self, key: Option<String>) -> Result<u64, MobileError> {
        self.guarded("Credentials::change_deepl_key", || {
            let request_id = self.next_request.fetch_add(1, Ordering::SeqCst) + 1;
            self.jobs.send(Job::DeepL { request_id, key })?;
            Ok(request_id)
        })
    }
}

#[uniffi::export]
impl Credentials {
    /// Checks a typed DeepL key and starts saving it in place of the old one.
    /// `DeepL` follows with the returned id.
    pub fn set_deepl_key(&self, key: String) -> Result<u64, DeepLKeyError> {
        let key = parse_deepl_key(&key).map_err(|why| match why {
            KeyError::TooLong => DeepLKeyError::TooLong,
            KeyError::Invalid => DeepLKeyError::Invalid,
        })?;
        let key = key.ok_or(DeepLKeyError::Empty)?;
        self.change_deepl_key(Some(key)).map_err(|_| DeepLKeyError::Unavailable)
    }

    /// Starts removing the saved DeepL key. `DeepL` follows with the
    /// returned id.
    pub fn remove_deepl_key(&self) -> Result<u64, MobileError> {
        self.change_deepl_key(None)
    }

    /// Takes the ready events.
    pub fn drain(&self) -> Result<Vec<CredentialsEvent>, MobileError> {
        self.guarded("Credentials::drain", || {
            let events = self.bridge.drain();
            if events.contains(&CredentialsEvent::WorkerGone) {
                self.closed.store(true, Ordering::SeqCst);
            }
            Ok(events)
        })
    }
}
