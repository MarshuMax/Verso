//! On-demand Bluetooth control.
//!
//! When `hid-passthrough` is installed on a jailbroken Kindle
//! (`/etc/upstart/hid-passthrough.conf`), this tile directly controls the
//! `hid-passthrough` Upstart job (resetting `boot_attempts` before manual
//! starts so repeated toggles never trip the 3-attempt lockout) and leaves
//! Amazon's `btfd` untouched so it never fights over `/dev/stpbt`.
//! Otherwise it falls back to Amazon's `btfd` (`com.lab126.btfd`), which owns
//! pairing and reconnects remembered devices by itself.

use anyhow::Result;

#[cfg(any(feature = "kindle", test))]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum InitctlState {
    Running,
    Starting,
    Stopping,
    Stopped,
}

#[cfg(any(feature = "kindle", test))]
impl InitctlState {
    fn is_on(self) -> bool {
        matches!(self, Self::Running | Self::Starting)
    }
}

/// Parses the state token from Upstart's `initctl status <job>` output,
/// e.g. `hid-passthrough start/running, process 2991` or
/// `hid-passthrough stop/waiting`.
#[cfg(any(feature = "kindle", test))]
fn parse_initctl_state(stdout: &str) -> Option<InitctlState> {
    let token = stdout.split_whitespace().nth(1)?.trim_end_matches(',');
    match token {
        "start/running" => Some(InitctlState::Running),
        "stop/waiting" => Some(InitctlState::Stopped),
        s if s.starts_with("start/") => Some(InitctlState::Starting),
        s if s.starts_with("stop/") => Some(InitctlState::Stopping),
        _ => None,
    }
}

/// Whether Bluetooth is on. None on a device without it, or when it can't be
/// read. One `lipc` call on the Kindle, so call it off the UI thread.
pub fn enabled() -> Option<bool> {
    imp::enabled()
}

/// Whether Bluetooth is on and not on its way off: it still reads as on while
/// the firmware has a switch off queued.
#[cfg(feature = "kindle")]
pub fn staying_on() -> bool {
    imp::staying_on()
}

/// Turns Bluetooth back on after an airplane-mode switch took it down;
/// `asked` is called once the switch on was sent.
#[cfg(feature = "kindle")]
pub fn bring_back(asked: &dyn Fn()) -> Result<()> {
    imp::bring_back(asked)
}

/// Turns Bluetooth on or off and waits until the device reports it, which
/// can take tens of seconds.
pub fn set_enabled(on: bool) -> Result<()> {
    imp::set_enabled(on)
}

#[cfg(feature = "kindle")]
mod imp {
    use super::{InitctlState, parse_initctl_state};
    use anyhow::{Context, Result, ensure};
    use std::path::Path;
    use std::process::Command;
    use std::sync::atomic::{AtomicBool, Ordering};
    use std::time::{Duration, Instant};

    const SERVICE: &str = "com.lab126.btfd";
    const HID_UPSTART_CONF: &str = "/etc/upstart/hid-passthrough.conf";
    const HID_BOOT_ATTEMPTS: &str = "/mnt/us/kindle_hid_passthrough/boot_attempts";
    const HID_JOB: &str = "hid-passthrough";
    const INITCTL: &str = "/sbin/initctl";
    const HID_SETTLE_TIMEOUT: Duration = Duration::from_secs(15);
    const HID_SETTLE_POLL: Duration = Duration::from_millis(200);
    /// `btfd` queues switches: one sent right after turning on waits for its
    /// reconnect attempt, about 20 s with nothing paired (measured).
    const SETTLE_TIMEOUT: Duration = Duration::from_secs(30);

    fn has_hid_passthrough() -> bool {
        Path::new(HID_UPSTART_CONF).exists() && Path::new(INITCTL).exists()
    }

    fn hid_state() -> Option<InitctlState> {
        let output = Command::new(INITCTL).args(["status", HID_JOB]).output().ok()?;
        if !output.status.success() {
            return None;
        }
        let stdout = std::str::from_utf8(&output.stdout).ok()?;
        parse_initctl_state(stdout)
    }

    fn set_hid_enabled(on: bool) -> Result<()> {
        let target = if on { InitctlState::Running } else { InitctlState::Stopped };
        if hid_state() == Some(target) {
            return Ok(());
        }
        if on && let Err(e) = std::fs::write(HID_BOOT_ATTEMPTS, b"0\n") {
            log::warn!("bluetooth({HID_JOB}): resetting {HID_BOOT_ATTEMPTS}: {e}");
        }
        let action = if on { "start" } else { "stop" };
        let output = Command::new(INITCTL)
            .args([action, HID_JOB])
            .output()
            .with_context(|| format!("running {INITCTL} {action} {HID_JOB}"))?;
        if !output.status.success() && hid_state() != Some(target) {
            let err = String::from_utf8_lossy(&output.stderr);
            anyhow::bail!("{INITCTL} {action} {HID_JOB} failed: {}", err.trim());
        }
        let start = Instant::now();
        while hid_state() != Some(target) {
            ensure!(
                start.elapsed() < HID_SETTLE_TIMEOUT,
                "{HID_JOB} didn't reach {target:?} within {HID_SETTLE_TIMEOUT:?}"
            );
            std::thread::sleep(HID_SETTLE_POLL);
        }
        Ok(())
    }

    /// How long to wait before reading `BTstate` again (a `lipc-get-prop`
    /// fork), `waited` into a wait: quick at first, where airplane mode takes
    /// Bluetooth down (about a second), slower through `btfd`'s long switches.
    fn settle_poll(waited: Duration) -> Duration {
        Duration::from_millis(match waited.as_secs() {
            0..2 => 250,
            2..10 => 500,
            _ => 1000,
        })
    }

    /// A switch off is waiting for `btfd`.
    static TURNING_OFF: AtomicBool = AtomicBool::new(false);

    pub fn staying_on() -> bool {
        if has_hid_passthrough() {
            // Turning Automatic Wi-Fi off only affects Amazon's `btfd`, not
            // `hid-passthrough`; never ask `wifi::Keeper` to bring `btfd` up
            // over `/dev/stpbt`.
            return false;
        }
        !TURNING_OFF.load(Ordering::Relaxed) && enabled() == Some(true)
    }

    pub fn enabled() -> Option<bool> {
        if has_hid_passthrough() {
            return hid_state().map(InitctlState::is_on);
        }
        let output = Command::new("lipc-get-prop").args(["-i", SERVICE, "BTstate"]).output().ok()?;
        if !output.status.success() {
            return None;
        }
        // 0 is off; 1 is on (measured). Anything higher counts as on.
        let state: u32 = std::str::from_utf8(output.stdout.trim_ascii()).ok()?.parse().ok()?;
        Some(state != 0)
    }

    pub fn bring_back(asked: &dyn Fn()) -> Result<()> {
        if has_hid_passthrough() {
            asked();
            return Ok(());
        }
        // Airplane mode takes Bluetooth down about a second after the switch
        // (measured). Until then it reads as on, and a switch on sent that
        // early is lost: Bluetooth ends up off. So wait for it to read off;
        // if it never does, ask anyway.
        let start = Instant::now();
        while enabled() == Some(true) && start.elapsed() < SETTLE_TIMEOUT {
            std::thread::sleep(settle_poll(start.elapsed()));
        }
        TURNING_OFF.store(false, Ordering::Relaxed);
        switch(true, asked)
    }

    pub fn set_enabled(on: bool) -> Result<()> {
        if has_hid_passthrough() {
            return set_hid_enabled(on);
        }
        TURNING_OFF.store(!on, Ordering::Relaxed);
        let result = switch(on, &|| {});
        TURNING_OFF.store(false, Ordering::Relaxed);
        result
    }

    /// `asked`: called once `btfd` took the switch, before it's done.
    fn switch(on: bool, asked: &dyn Fn()) -> Result<()> {
        let value = if on { "1:1" } else { "0:1" };
        let output =
            Command::new("lipc-set-prop").args([SERVICE, "BTenable", value]).output().context("switching Bluetooth")?;
        ensure!(output.status.success(), "couldn't set {SERVICE} BTenable");
        asked();
        let start = Instant::now();
        while enabled() != Some(on) {
            ensure!(start.elapsed() < SETTLE_TIMEOUT, "Bluetooth didn't switch within {SETTLE_TIMEOUT:?}");
            std::thread::sleep(settle_poll(start.elapsed()));
        }
        Ok(())
    }
}

/// The simulated device has Bluetooth, off until switched.
#[cfg(not(feature = "kindle"))]
mod imp {
    use anyhow::Result;
    use std::sync::atomic::{AtomicBool, Ordering};

    static ENABLED: AtomicBool = AtomicBool::new(false);

    pub fn enabled() -> Option<bool> {
        Some(ENABLED.load(Ordering::Relaxed))
    }

    pub fn set_enabled(on: bool) -> Result<()> {
        ENABLED.store(on, Ordering::Relaxed);
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_upstart_initctl_states() {
        assert_eq!(parse_initctl_state("hid-passthrough start/running, process 2991\n"), Some(InitctlState::Running));
        assert_eq!(parse_initctl_state("hid-passthrough stop/waiting\n"), Some(InitctlState::Stopped));
        assert_eq!(parse_initctl_state("hid-passthrough start/pre-start, process 100\n"), Some(InitctlState::Starting));
        assert_eq!(parse_initctl_state("hid-passthrough stop/stopping, process 100\n"), Some(InitctlState::Stopping));
        assert!(InitctlState::Running.is_on());
        assert!(InitctlState::Starting.is_on());
        assert!(!InitctlState::Stopped.is_on());
        assert!(!InitctlState::Stopping.is_on());
        assert_eq!(parse_initctl_state(""), None);
        assert_eq!(parse_initctl_state("initctl: Unknown job: hid-passthrough\n"), None);
    }
}
