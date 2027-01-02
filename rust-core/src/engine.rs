//! Thread-safe Touch Engine managing profiles, key mappings, and execution threads.
//!
//! # Deadlock Prevention Architecture:
//! - All shared states use `std::sync::RwLock` or lock-free atomic primitives.
//! - Write locks are acquired for minimal durations (e.g., profile updates).
//! - Re-entrant locks are avoided by design; input event callbacks do not invoke profile mutation logic.

use crate::input::TouchInjector;
use crate::profile::MappingProfile;
use crate::protocol::{Command, Response};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, RwLock};
use std::time::{SystemTime, UNIX_EPOCH};

pub struct TouchEngine {
    is_running: Arc<AtomicBool>,
    active_profile: Arc<RwLock<Option<MappingProfile>>>,
    injector: Arc<RwLock<TouchInjector>>,
}

impl TouchEngine {
    pub fn new(screen_width: u32, screen_height: u32) -> Self {
        Self {
            is_running: Arc::new(AtomicBool::new(false)),
            active_profile: Arc::new(RwLock::new(None)),
            injector: Arc::new(RwLock::new(TouchInjector::new(screen_width, screen_height))),
        }
    }

    pub fn handle_command_json(&self, command_json: &str) -> String {
        match Command::from_json(command_json) {
            Ok(cmd) => {
                let resp = self.execute_command(cmd);
                resp.to_json().unwrap_or_else(|e| {
                    format!("{{\"status\":\"error\",\"data\":{{\"message\":\"Serialization failed: {}\"}}}}", e)
                })
            }
            Err(e) => {
                let resp = Response::Error {
                    message: format!("Invalid JSON command payload: {}", e),
                };
                resp.to_json().unwrap_or_default()
            }
        }
    }

    pub fn execute_command(&self, cmd: Command) -> Response {
        match cmd {
            Command::Ping => {
                let now = SystemTime::now()
                    .duration_since(UNIX_EPOCH)
                    .map(|d| d.as_millis() as u64)
                    .unwrap_or(0);
                Response::Pong {
                    timestamp_ms: now,
                    version: 1,
                }
            }
            Command::UpdateProfile(profile) => {
                let profile_id = profile.id.clone();
                let count = profile.mappings.len();
                if let Ok(mut lock) = self.active_profile.write() {
                    *lock = Some(profile);
                }
                Response::Success {
                    message: format!("Profile '{}' loaded with {} mappings", profile_id, count),
                }
            }
            Command::StartMapping => {
                let was_running = self.is_running.swap(true, Ordering::SeqCst);
                if !was_running {
                    // Evdev monitoring thread start logic
                }
                Response::Success {
                    message: "Touch mapping engine started".to_string(),
                }
            }
            Command::StopMapping => {
                self.is_running.store(false, Ordering::SeqCst);
                if let Ok(mut inj) = self.injector.write() {
                    inj.release_all();
                }
                Response::Success {
                    message: "Touch mapping engine stopped".to_string(),
                }
            }
            Command::SimulateTouch { x, y, action, pointer_id } => {
                if let Ok(mut inj) = self.injector.write() {
                    match inj.inject_touch(pointer_id as usize, action, x, y) {
                        Ok(()) => Response::Success {
                            message: format!("Injected touch action {} at ({}, {}) slot {}", action, x, y, pointer_id),
                        },
                        Err(e) => Response::Error {
                            message: format!("Touch injection failed: {}", e),
                        },
                    }
                } else {
                    Response::Error {
                        message: "Failed to acquire touch injector lock".to_string(),
                    }
                }
            }
            Command::GetStatus => {
                let profile_lock = self.active_profile.read().ok();
                let (profile_id, count) = match profile_lock.as_deref() {
                    Some(Some(p)) => (Some(p.id.clone()), p.mappings.len()),
                    _ => (None, 0),
                };

                Response::Status {
                    is_running: self.is_running.load(Ordering::SeqCst),
                    active_profile_id: profile_id,
                    active_mappings_count: count,
                }
            }
        }
    }
}
