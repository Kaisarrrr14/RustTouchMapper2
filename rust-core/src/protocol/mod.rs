//! IPC Protocol definition for JSON/Binary messages exchanged between Android Kotlin host
//! and Rust Touch Engine daemon.

use crate::profile::MappingProfile;
use serde::{Deserialize, Serialize};

/// Incoming command request sent to RustTouchEngine.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "type", content = "payload", rename_all = "snake_case")]
pub enum Command {
    /// Connectivity check request.
    Ping,
    /// Update active mapping profile.
    UpdateProfile(MappingProfile),
    /// Start processing key events and injecting touches.
    StartMapping,
    /// Stop active mapping.
    StopMapping,
    /// Simulate manual touch event for calibration or testing.
    SimulateTouch {
        x: f32,
        y: f32,
        action: i32, // 0 = Down, 1 = Up, 2 = Move
        pointer_id: i32,
    },
    /// Query current engine status.
    GetStatus,
}

/// Outgoing response produced by RustTouchEngine.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "status", content = "data", rename_all = "snake_case")]
pub enum Response {
    /// Pong heartbeat with engine timestamp.
    Pong { timestamp_ms: u64, version: i32 },
    /// Engine operational status.
    Status {
        is_running: bool,
        active_profile_id: Option<String>,
        active_mappings_count: usize,
    },
    /// Command execution success.
    Success { message: String },
    /// Command execution error.
    Error { message: String },
}

impl Command {
    pub fn from_json(json_str: &str) -> Result<Self, serde_json::Error> {
        serde_json::from_str(json_str)
    }

    pub fn to_json(&self) -> Result<String, serde_json::Error> {
        serde_json::to_string(self)
    }
}

impl Response {
    pub fn to_json(&self) -> Result<String, serde_json::Error> {
        serde_json::to_string(self)
    }
}
