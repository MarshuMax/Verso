//! Host tests for the dictionary object: fixture StarDict dictionaries,
//! word-form packs, a signed local catalog and the phone battery/network rules.

use std::collections::HashMap;
use std::fs;
use std::path::Path;
use std::sync::Arc;
use std::time::{Duration, Instant};

use flate2::write::GzEncoder;
use verso_core::dictionary::downloads::Source;
use verso_core::net::test_server::{Reply as Serve, Server};
use verso_core::store::Store;
use verso_update::{CATALOG_FORMAT, Catalog, Languages, Pack, sha256_hex};

use super::*;
use crate::library::tests::{TestWaker, test_app};

fn wait_dictionary(dictionary: &Dictionary, mut found: impl FnMut(&DictionaryEvent) -> bool) -> Vec<DictionaryEvent> {
    let deadline = Instant::now() + Duration::from_secs(10);
    let mut all = Vec::new();
    loop {
        all.extend(dictionary.drain().expect("drain"));
        if all.iter().any(&mut found) {
            return all;
        }
        assert!(Instant::now() < deadline, "timed out waiting for a dictionary event; got {all:?}");
        std::thread::sleep(Duration::from_millis(5));
    }
}

fn stardict_data(stem: &str, name: &str, entries: &[(&str, &str)]) -> Vec<(String, Vec<u8>)> {
    let mut idx = Vec::new();
    let mut data = Vec::new();
    for (word, text) in entries {
        idx.extend_from_slice(word.as_bytes());
        idx.push(0);
        idx.extend_from_slice(&(data.len() as u32).to_be_bytes());
        idx.extend_from_slice(&(text.len() as u32).to_be_bytes());
        data.extend_from_slice(text.as_bytes());
    }
    let ifo = format!(
        "StarDict's dict ifo file\nversion=3.0.0\nbookname={name}\nwordcount={}\nsynwordcount=0\nidxfilesize={}\nsametypesequence=m\n",
        entries.len(),
        idx.len()
    );
    vec![(format!("{stem}.ifo"), ifo.into_bytes()), (format!("{stem}.idx"), idx), (format!("{stem}.dict"), data)]
}

fn write_stardict(ifo: &Path, name: &str, entries: &[(&str, &str)]) {
    fs::create_dir_all(ifo.parent().unwrap()).unwrap();
    let stem = ifo.file_stem().unwrap().to_string_lossy();
    for (relative, bytes) in stardict_data(&stem, name, entries) {
        fs::write(ifo.parent().unwrap().join(relative), bytes).unwrap();
    }
}

struct TestKey {
    pk: minisign::PublicKey,
    sk: minisign::SecretKey,
}

impl TestKey {
    fn new() -> Self {
        let pair = minisign::KeyPair::generate_unencrypted_keypair(minisign::KeyAlgorithm::Ed25519).unwrap();
        Self { pk: pair.pk, sk: pair.sk }
    }

    fn public(&self) -> String {
        self.pk.to_box().unwrap().into_string()
    }

    fn sign(&self, bytes: &[u8], comment: &str) -> String {
        minisign::sign(Some(&self.pk), &self.sk, bytes, Some(comment), None).unwrap().into_string()
    }
}

fn pack_archive(id: &str, name: &str, from: &str, version: &str, word: &str, text: &str) -> (Pack, Vec<u8>) {
    let mut files = stardict_data(id, name, &[(word, text)]);
    files.push(("pack.json".into(), format!(r#"{{"id":"{id}","version":"{version}"}}"#).into_bytes()));
    files.push(("LICENSE.txt".into(), b"Test licence".to_vec()));
    let unpacked: u64 = files.iter().map(|(_, bytes)| bytes.len() as u64).sum();
    let mut tar = tar::Builder::new(GzEncoder::new(Vec::new(), flate2::Compression::fast()));
    for (name, bytes) in &files {
        let mut header = tar::Header::new_gnu();
        header.set_size(bytes.len() as u64);
        header.set_mode(0o644);
        header.set_cksum();
        tar.append_data(&mut header, name, bytes.as_slice()).unwrap();
    }
    let bytes = tar.into_inner().unwrap().finish().unwrap();
    let sha256 = sha256_hex(&bytes);
    let pack = Pack {
        id: id.into(),
        version: version.into(),
        name: name.into(),
        description: "A small test dictionary.".into(),
        kind: "dictionary".into(),
        languages: Languages { from: from.into(), to: "en".into() },
        variant: "full".into(),
        download: bytes.len() as u64,
        unpacked,
        archive: format!("{id}-{}.tar.gz", &sha256[..16]),
        sha256,
        index_format: 2,
        licence: "CC BY-SA 4.0".into(),
        attribution: "Test data.".into(),
        source_url: "https://example.org/".into(),
        min_app: "0.1.0".parse().unwrap(),
    };
    (pack, bytes)
}

fn server_with_pack(key: &TestKey, pack: &Pack, archive: &[u8]) -> Server {
    let catalog = Catalog { format: CATALOG_FORMAT, generated: "2026-12-18".into(), packs: vec![pack.clone()] };
    let catalog_bytes = serde_json::to_vec(&catalog).unwrap();
    let signature = key.sign(&catalog_bytes, &verso_update::catalog_trusted_comment(&catalog));
    let mut files: HashMap<String, Serve> = HashMap::new();
    files.insert("/dictionary-catalog.json".into(), Serve::Ok(catalog_bytes));
    files.insert("/dictionary-catalog.json.minisig".into(), Serve::Ok(signature.into_bytes()));
    files.insert(format!("/{}", pack.archive), Serve::Ranged(archive.to_vec()));
    let files = Arc::new(files);
    Server::answering(move |request| files.get(&request.path).cloned().unwrap_or(Serve::Status(404)))
}

fn complete_lookup(events: &[DictionaryEvent], request_id: u64) -> Option<LookupResult> {
    events.iter().rev().find_map(|event| match event {
        DictionaryEvent::Lookup { result } if result.request_id == request_id && result.complete => {
            Some(result.clone())
        }
        _ => None,
    })
}

#[test]
fn lookup_finds_a_fixture_word_and_its_base_form() {
    let waker = TestWaker::new();
    let (dir, app) = test_app(waker);
    let ifo = dir.path().join("files/verso/dictionaries/en-fixture.ifo");
    write_stardict(&ifo, "English fixture", &[("cat", "a small animal")]);
    verso_core::dictionary::write_pack(&dir.path().join("files/verso/wordforms/en.vwf"), "en", &[("cats", &["cat"])]);
    let dictionary = app.dictionary().unwrap();

    let request = dictionary.lookup("cat".into(), Some("en".into())).unwrap();
    let events = wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == request && result.complete),
    );
    let result = complete_lookup(&events, request).expect("complete exact lookup");
    assert_eq!(result.state, LookupState::Found);
    assert_eq!(result.query, "cat");
    assert_eq!(result.dictionary.as_ref().unwrap().name, "English fixture");
    assert_eq!(result.dictionary.as_ref().unwrap().base_forms, None);
    let entry = &result.dictionary.as_ref().unwrap().entries[0];
    assert_eq!(entry.headword, "cat");
    assert!(entry.blocks.iter().any(|b| b.text.contains("a small animal")));
    assert_eq!(result.matches.len(), 1);
    assert_eq!(result.matches[0].dictionary_name, "English fixture");
    assert_eq!(result.matches[0].headwords, ["cat"]);
    assert_eq!(result.matches[0].base_forms, None);

    let request = dictionary.lookup("cats".into(), Some("en".into())).unwrap();
    let events = wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == request && result.complete),
    );
    let result = complete_lookup(&events, request).expect("complete base-form lookup");
    assert_eq!(result.state, LookupState::Found);
    let definition = result.dictionary.as_ref().unwrap();
    let forms = definition.base_forms.as_ref().expect("base form used");
    assert_eq!((forms.query.as_str(), forms.count, forms.parts), ("cats", 1, false));
    assert_eq!(definition.entries[0].headword, "cat");
    assert_eq!(result.matches[0].base_forms, Some(1));
}

#[test]
fn a_newer_lookup_drops_the_older_reply() {
    let waker = TestWaker::new();
    let (dir, app) = test_app(waker);
    let ifo = dir.path().join("files/verso/dictionaries/en-fixture.ifo");
    write_stardict(&ifo, "English fixture", &[("dog", "a pet"), ("cat", "a small animal")]);
    let dictionary = app.dictionary().unwrap();

    let old = dictionary.lookup("dog".into(), Some("en".into())).unwrap();
    let new = dictionary.lookup("cat".into(), Some("en".into())).unwrap();
    let events = wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == new && result.complete),
    );
    let result = complete_lookup(&events, new).expect("newer lookup");
    assert_eq!(result.state, LookupState::Found);
    assert_eq!(result.dictionary.unwrap().entries[0].headword, "cat");
    assert!(
        !events.iter().any(|event| { matches!(event, DictionaryEvent::Lookup { result } if result.request_id == old) })
    );
}

#[test]
fn show_opens_another_matching_dictionary_for_the_same_lookup() {
    let waker = TestWaker::new();
    let (dir, app) = test_app(waker);
    write_stardict(&dir.path().join("files/verso/dictionaries/a.ifo"), "Alpha", &[("cat", "first definition")]);
    write_stardict(&dir.path().join("files/verso/dictionaries/b.ifo"), "Beta", &[("cat", "second definition")]);
    let dictionary = app.dictionary().unwrap();

    let request = dictionary.lookup("cat".into(), Some("en".into())).unwrap();
    let events = wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == request && result.complete),
    );
    let first = complete_lookup(&events, request).expect("complete lookup");
    assert_eq!(first.matches.len(), 2);
    let shown = first.dictionary.as_ref().unwrap().id.clone();
    let other = first.matches.iter().find(|m| m.dictionary_id != shown).unwrap().dictionary_id.clone();

    dictionary.show(other.clone()).unwrap();
    let events = wait_dictionary(&dictionary, |event| {
        matches!(event, DictionaryEvent::Lookup { result }
            if result.request_id == request && result.dictionary.as_ref().is_some_and(|d| d.id == other))
    });
    let second = complete_lookup(&events, request).expect("the other dictionary's definition");
    let entry = &second.dictionary.as_ref().unwrap().entries[0];
    assert!(entry.blocks.iter().any(|b| b.text.contains("definition")));
    assert_ne!(second.dictionary.as_ref().unwrap().name, first.dictionary.as_ref().unwrap().name);
    assert_eq!(second.matches.len(), 2);
}

#[test]
fn a_download_refused_by_battery_says_why() {
    let waker = TestWaker::new();
    let (_dir, app) = test_app(waker);
    let dictionary = app.dictionary().unwrap();
    dictionary.install_pack("any-pack".into(), BatteryReading { percent: 5, charging: false }).unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => packs.failed.iter().any(|failed| failed.id == "any-pack"),
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    let failure = packs.failed.iter().find(|failed| failed.id == "any-pack").unwrap();
    assert_eq!(failure.error, PackError::LowBattery { percent: 5, minimum: verso_core::download::MIN_BATTERY });
}

#[test]
fn an_installed_pack_shows_up_and_lookups_use_it_without_restart() {
    let root = tempfile::tempdir().unwrap();
    fs::create_dir_all(root.path()).unwrap();
    let store = Store::at(root.path().to_path_buf());
    let key = TestKey::new();
    let (pack, archive) = pack_archive("de-test", "German test", "de", "1111111111111111", "Hund", "dog");
    let server = server_with_pack(&key, &pack, &archive);
    let source = Source { url: server.url("/dictionary-catalog.json"), keys: vec![key.public()] };
    let waker = TestWaker::new();
    let dictionary = Dictionary::open(store, crate::app::app_version().unwrap(), source, waker).unwrap();

    dictionary.refresh().unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => {
            !packs.fetching
                && packs.catalog.as_ref().is_some_and(|catalog| catalog.packs.iter().any(|p| p.id == "de-test"))
        }
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    assert!(packs.installed.is_empty());
    assert_eq!(packs.catalog.as_ref().unwrap().packs[0].language_from, "de");
    assert_eq!(packs.catalog.as_ref().unwrap().packs[0].language_to, "en");

    dictionary.install_pack("de-test".into(), BatteryReading { percent: 80, charging: false }).unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => {
            packs.working.is_none() && packs.installed.iter().any(|pack| pack.id == "de-test")
        }
        _ => false,
    });
    assert!(events.iter().any(|event| {
        match event {
            DictionaryEvent::Packs { packs } => packs
                .installed
                .iter()
                .any(|pack| pack.id == "de-test" && pack.installed_version.as_deref() == Some("1111111111111111")),
            _ => false,
        }
    }));

    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => {
            packs.dictionaries.iter().any(|dictionary| dictionary.pack_id.as_deref() == Some("de-test"))
        }
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    let installed =
        packs.dictionaries.iter().find(|dictionary| dictionary.pack_id.as_deref() == Some("de-test")).unwrap();
    assert_eq!(installed.name, "German test");
    assert!(installed.enabled);

    let request = dictionary.lookup("Hund".into(), Some("de".into())).unwrap();
    let events = wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == request && result.complete),
    );
    let result = complete_lookup(&events, request).expect("lookup uses the installed pack");
    assert_eq!(result.state, LookupState::Found);
    let definition = result.dictionary.unwrap();
    assert_eq!(definition.name, "German test");
    assert_eq!(definition.entries[0].headword, "Hund");
    assert!(definition.entries[0].blocks.iter().any(|b| b.text.contains("dog")));
}

#[test]
fn offline_says_so() {
    let waker = TestWaker::new();
    let (_dir, app) = test_app(waker);
    let dictionary = app.dictionary().unwrap();

    dictionary.refresh().unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => !packs.fetching && packs.catalog_error.is_some(),
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    assert_eq!(packs.catalog_error, Some(PackError::NoNetwork));

    dictionary.install_pack("en-test".into(), BatteryReading { percent: 80, charging: true }).unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => packs.failed.iter().any(|failed| failed.id == "en-test"),
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    let failure = packs.failed.iter().find(|failed| failed.id == "en-test").unwrap();
    assert_eq!(failure.error, PackError::NoNetwork);
}

#[test]
fn prepared_book_language_is_used_when_a_lookup_omits_it() {
    let waker = TestWaker::new();
    let (dir, app) = test_app(waker);
    let ifo = dir.path().join("files/verso/dictionaries/de-fixture.ifo");
    write_stardict(&ifo, "German fixture", &[("Hund", "dog")]);
    verso_core::dictionary::write_pack(&dir.path().join("files/verso/wordforms/de.vwf"), "de", &[("Hunde", &["Hund"])]);
    let dictionary = app.dictionary().unwrap();
    dictionary.prepare(None, "de".into());
    let request = dictionary.lookup("Hunde".into(), None).unwrap();
    let events = wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == request && result.complete),
    );
    let result = complete_lookup(&events, request).expect("base form via prepared language");
    assert_eq!(result.state, LookupState::Found);
    let definition = result.dictionary.as_ref().unwrap();
    assert_eq!(definition.base_forms.as_ref().unwrap().count, 1);
    assert_eq!(definition.entries[0].headword, "Hund");
}

#[test]
fn installed_dictionaries_can_be_disabled_and_reordered() {
    let root = tempfile::tempdir().unwrap();
    fs::create_dir_all(root.path()).unwrap();
    let store = Store::at(root.path().to_path_buf());
    write_stardict(&root.path().join("dictionaries/a.ifo"), "Alpha", &[("a", "first")]);
    write_stardict(&root.path().join("dictionaries/b.ifo"), "Beta", &[("b", "second")]);
    let server = Server::start(vec![("/dictionary-catalog.json", Serve::Status(404))]);
    let source = Source { url: server.url("/dictionary-catalog.json"), keys: Vec::new() };
    let waker = TestWaker::new();
    let dictionary = Dictionary::open(store, crate::app::app_version().unwrap(), source, waker).unwrap();
    dictionary.refresh().unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => packs.dictionaries.len() == 2,
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    let names = |packs: &PacksSnapshot| packs.dictionaries.iter().map(|d| d.name.clone()).collect::<Vec<_>>();
    let beta = packs.dictionaries.iter().find(|d| d.name == "Beta").unwrap().id.clone();
    assert_eq!(names(&packs), ["Alpha", "Beta"]);

    dictionary.set_dictionary_enabled(beta.clone(), false).unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => packs.dictionaries.iter().any(|d| d.id == beta && !d.enabled),
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    assert!(!packs.dictionaries.iter().find(|d| d.id == beta).unwrap().enabled);

    dictionary.set_dictionary_enabled(beta.clone(), true).unwrap();
    wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => packs.dictionaries.iter().any(|d| d.id == beta && d.enabled),
        _ => false,
    });
    dictionary.move_dictionary(beta.clone(), 0).unwrap();
    let events = wait_dictionary(&dictionary, |event| match event {
        DictionaryEvent::Packs { packs } => packs.dictionaries.first().is_some_and(|d| d.id == beta),
        _ => false,
    });
    let packs = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            DictionaryEvent::Packs { packs } => Some(packs),
            _ => None,
        })
        .unwrap();
    assert_eq!(names(&packs), ["Beta", "Alpha"]);
}

#[test]
fn pack_errors_keep_their_categories() {
    use verso_core::dictionary::downloads::{InstallError, NetworkError};
    use verso_core::net::FetchError;
    assert_eq!(
        packs::map_install_error(&InstallError::Network(NetworkError::Release(verso_update::Error::BadSignature))),
        PackError::Signature
    );
    assert_eq!(packs::map_install_error(&InstallError::Damaged("mismatch".into())), PackError::Damaged);
    assert_eq!(
        packs::map_install_error(&InstallError::LowBattery(7)),
        PackError::LowBattery { percent: 7, minimum: verso_core::download::MIN_BATTERY }
    );
    assert_eq!(
        packs::map_install_error(&InstallError::NotEnoughSpace { needed: 30, free: 10 }),
        PackError::NotEnoughSpace { needed: 30, free: 10 }
    );
    assert_eq!(
        packs::map_install_error(&InstallError::Network(NetworkError::Fetch(FetchError::Status(503)))),
        PackError::HttpStatus { status: 503 }
    );
}

#[test]
fn show_after_the_dictionaries_changed_looks_the_word_up_again() {
    let (dir, app) = test_app(TestWaker::new());
    write_stardict(&dir.path().join("files/verso/dictionaries/a.ifo"), "Alpha", &[("cat", "first definition")]);
    write_stardict(&dir.path().join("files/verso/dictionaries/b.ifo"), "Beta", &[("cat", "second definition")]);
    write_stardict(&dir.path().join("files/verso/dictionaries/c.ifo"), "Gamma", &[("dog", "third definition")]);
    let dictionary = app.dictionary().unwrap();

    let request = dictionary.lookup("cat".into(), Some("en".into())).unwrap();
    let events = wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == request && result.complete),
    );
    let first = complete_lookup(&events, request).expect("complete lookup");
    let shown = first.dictionary.as_ref().unwrap().id.clone();
    let other = first.matches.iter().find(|m| m.dictionary_id != shown).unwrap().dictionary_id.clone();

    dictionary.refresh().unwrap();
    wait_dictionary(&dictionary, |e| matches!(e, DictionaryEvent::Packs { packs } if packs.dictionaries.len() == 3));
    let gamma = dictionary.packs().unwrap().dictionaries.iter().find(|d| d.name == "Gamma").unwrap().id.clone();
    // Turning a dictionary off moves the service revision, ending the session.
    dictionary.set_dictionary_enabled(gamma, false).unwrap();
    dictionary.show(other.clone()).unwrap();
    let events = wait_dictionary(&dictionary, |event| {
        matches!(event, DictionaryEvent::Lookup { result }
            if result.request_id == request && result.dictionary.as_ref().is_some_and(|d| d.id == other))
    });
    let second = complete_lookup(&events, request).expect("the tapped dictionary's definition");
    assert_eq!(second.dictionary.as_ref().unwrap().id, other);
}

#[test]
fn reader_closed_forgets_the_lookup() {
    let (dir, app) = test_app(TestWaker::new());
    write_stardict(&dir.path().join("files/verso/dictionaries/a.ifo"), "Alpha", &[("cat", "first definition")]);
    let dictionary = app.dictionary().unwrap();
    let request = dictionary.lookup("cat".into(), Some("en".into())).unwrap();
    wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == request && result.complete),
    );
    dictionary.reader_closed().unwrap();
    assert!(dictionary.state.lock_unpoisoned().active_lookup.is_none());
    // A lookup afterwards still works: Hunspell and the indexes load again.
    let again = dictionary.lookup("cat".into(), Some("en".into())).unwrap();
    wait_dictionary(
        &dictionary,
        |event| matches!(event, DictionaryEvent::Lookup { result } if result.request_id == again && result.complete),
    );
}
