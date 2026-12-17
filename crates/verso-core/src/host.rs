//! What an app gives its core store besides folders and configuration. The
//! store asks when one of its services starts, not before: an app may have to
//! read the device to answer.

use crate::device::KeepAwake;
use crate::network::Network;
use crate::sync::config::ReadestLogin;
use std::sync::Arc;

/// The app behind a store. It must not hold the store itself: the store's
/// services keep what it gives them.
pub trait Host: Send + Sync {
    /// The network, for a service that uses it.
    fn network(&self) -> Arc<dyn Network>;
    /// Keeps the device awake during dictionary downloads.
    fn keep_awake(&self) -> KeepAwake;
    /// Saves Readest's login with the app's settings, for progress sync's
    /// thread. False when it couldn't be saved.
    fn login_saver(&self) -> Box<dyn Fn(ReadestLogin) -> bool + Send>;
    /// Pushes the saved configuration if it couldn't be read before, so a
    /// worker about to start doesn't get the defaults that stood in for it.
    fn refresh_config(&self);
}
