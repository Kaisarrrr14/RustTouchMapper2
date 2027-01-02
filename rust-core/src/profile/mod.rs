//! Key mapping profile definitions and spatial coordinate transformations.

use serde::{Deserialize, Serialize};

/// Mode of action when a key event is triggered.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum MappingMode {
    /// Single tap at target (x, y) coordinates.
    SingleTap,
    /// Continuous rapid tap while holding key.
    RapidTap { cps: u32 },
    /// Directional joystick movement mapping (Up, Down, Left, Right).
    Joystick { direction: String, deadzone: f32 },
    /// Swipe gesture between starting (x, y) and ending (end_x, end_y) over duration_ms.
    Swipe { end_x: f32, end_y: f32, duration_ms: u64 },
    /// Macro sequence of touch steps.
    Macro { steps_json: String },
}

/// Key mapping entry associating a physical or gamepad keycode with screen touch coordinates.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct KeyMapping {
    pub id: String,
    pub key_code: i32,
    pub key_name: String,
    pub target_x: f32,
    pub target_y: f32,
    pub mode: MappingMode,
    pub radius: f32,
}

/// Complete mapping profile configuration for an application or game.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct MappingProfile {
    pub id: String,
    pub name: String,
    pub package_name: String,
    pub mappings: Vec<KeyMapping>,
    pub screen_width: u32,
    pub screen_height: u32,
    pub is_enabled: bool,
}

impl Default for MappingProfile {
    fn default() -> Self {
        Self {
            id: "default".to_string(),
            name: "Default Profile".to_string(),
            package_name: "com.example.game".to_string(),
            mappings: Vec::new(),
            screen_width: 1920,
            screen_height: 1080,
            is_enabled: true,
        }
    }
}
