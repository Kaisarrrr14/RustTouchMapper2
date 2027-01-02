//! RustTouchMapper Core Engine Library
//!
//! Provides high-performance key-to-touch mapping, multi-touch tracking,
//! evdev device parsing, and uinput touch event injection for Android.
//!
//! # SELinux & Android Device Context:
//! - Requires execution under UID 2000 (`shell`/ADB) or UID 0 (`root`) to access `/dev/uinput`
//!   and `/dev/input/event*` nodes.
//! - On Android 10+ (API 29+), strict SELinux rules enforce DAC and MAC checks on uinput nodes.
//!   Shizuku user services execute within `u:r:shell:s0` domain, granting permission to create
//!   virtual uinput touchscreens.

pub mod engine;
pub mod input;
pub mod profile;
pub mod protocol;

pub use engine::TouchEngine;
pub use profile::{KeyMapping, MappingMode, MappingProfile};
pub use protocol::{Command, Response};
