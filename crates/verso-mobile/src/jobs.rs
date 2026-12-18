//! A background thread for one object's slow work (files, decoding), so no
//! bridge call blocks.

use std::sync::mpsc::{self, Sender};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;

use verso_core::lock::MutexExt;

use crate::bridge::Bridge;
use crate::error::MobileError;

/// A single background thread taking jobs through a channel. If the thread
/// dies (for example on a panic), its guard posts `gone` so nothing waits
/// forever on a closed channel.
pub(crate) struct JobWorker<J> {
    tx: Mutex<Option<Sender<J>>>,
    join: Mutex<Option<JoinHandle<()>>>,
}

impl<J: Send + 'static> JobWorker<J> {
    pub(crate) fn spawn<E: Send + 'static>(
        name: &str,
        bridge: Arc<Bridge<E>>,
        gone: E,
        mut handle: impl FnMut(J) + Send + 'static,
    ) -> std::io::Result<Self> {
        struct GoneGuard<E> {
            bridge: Arc<Bridge<E>>,
            gone: Option<E>,
        }
        impl<E> Drop for GoneGuard<E> {
            fn drop(&mut self) {
                if let Some(gone) = self.gone.take() {
                    self.bridge.post_always(gone);
                }
            }
        }
        let (tx, rx) = mpsc::channel();
        let join = std::thread::Builder::new().name(name.to_owned()).spawn(move || {
            let mut guard = GoneGuard { bridge, gone: Some(gone) };
            // Dropped before the guard speaks: a job sent after `gone` came
            // is refused, never left in a channel nobody reads.
            let rx = rx;
            while let Ok(job) = rx.recv() {
                handle(job);
            }
            guard.gone = None;
        })?;
        Ok(Self { tx: Mutex::new(Some(tx)), join: Mutex::new(Some(join)) })
    }

    pub(crate) fn send(&self, job: J) -> Result<(), MobileError> {
        let tx = self.tx.lock_unpoisoned();
        let Some(tx) = tx.as_ref() else {
            return Err(MobileError::WorkerGone);
        };
        tx.send(job).map_err(|_| MobileError::WorkerGone)
    }
}

impl<J> Drop for JobWorker<J> {
    fn drop(&mut self) {
        drop(self.tx.lock_unpoisoned().take());
        if let Some(join) = self.join.lock_unpoisoned().take() {
            let _ = join.join();
        }
    }
}
