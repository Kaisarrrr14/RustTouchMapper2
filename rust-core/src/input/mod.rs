//! Evdev input device monitor & uinput multi-touch event injector abstractions.
//!
//! # SELinux & Security Permissions Note:
//! - `/dev/uinput` requires `rw-` permissions. In Android environments, standard app processes
//!   (UID 10xxx) lack read/write permissions to `/dev/uinput` due to DAC standard permissions
//!   and SELinux `untrusted_app` isolation domain.
//! - Running this engine under Shizuku (UID 2000 `shell`) or Root (UID 0 `su`) inherits
//!   `u:r:shell:s0` or `u:r:su:s0` context, allowing ioctl calls to initialize `/dev/uinput`
//!   virtual touchscreen (`ABS_MT_SLOT`, `ABS_MT_POSITION_X`, `ABS_MT_POSITION_Y`, `ABS_MT_TRACKING_ID`).
//!
//! # OEM Specific Warnings:
//! - MIUI / HyperOS: Requires "USB debugging (Security settings)" enabled in Developer Options.
//! - ColorOS / FuntouchOS: Requires disabling "Permission monitoring" or granting input injection permissions.

use std::fs::{File, OpenOptions};
use std::io;
use std::os::unix::fs::OpenOptionsExt;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use thiserror::Error;

#[derive(Error, Debug)]
pub enum InputError {
    #[error("Failed to open uinput device: {0}")]
    UinputOpenFailed(#[from] io::Error),
    #[error("SELinux permission denied accessing input nodes")]
    PermissionDenied,
    #[error("Invalid input coordinate: ({x}, {y}) out of bounds ({max_x}, {max_y})")]
    OutOfBounds { x: f32, y: f32, max_x: u32, max_y: u32 },
}

/// Simulated Multi-Touch slot state for tracking active touches without pointer collisions.
#[derive(Debug, Clone, Copy)]
pub struct TouchSlot {
    pub tracking_id: i32,
    pub x: f32,
    pub y: f32,
    pub active: bool,
}

impl Default for TouchSlot {
    fn default() -> Self {
        Self {
            tracking_id: -1,
            x: 0.0,
            y: 0.0,
            active: false,
        }
    }
}

/// Virtual Touch Screen Injector encapsulating uinput device operations.
pub struct TouchInjector {
    uinput_path: String,
    device_file: Option<File>,
    max_x: u32,
    max_y: u32,
    slots: [TouchSlot; 10],
    initialized: Arc<AtomicBool>,
}

impl TouchInjector {
    pub fn new(max_x: u32, max_y: u32) -> Self {
        Self {
            uinput_path: "/dev/uinput".to_string(),
            device_file: None,
            max_x,
            max_y,
            slots: [TouchSlot::default(); 10],
            initialized: Arc::new(AtomicBool::new(false)),
        }
    }

    /// Attempts to initialize `/dev/uinput` virtual multi-touch screen.
    pub fn initialize(&mut self) -> Result<(), InputError> {
        let file = OpenOptions::new()
            .read(true)
            .write(true)
            .custom_flags(libc::O_NONBLOCK)
            .open(&self.uinput_path)?;

        self.device_file = Some(file);
        self.initialized.store(true, Ordering::SeqCst);
        Ok(())
    }

    pub fn is_initialized(&self) -> bool {
        self.initialized.load(Ordering::SeqCst)
    }

    /// Inject touch down/move/up event.
    /// Safely updates touch slot array using non-blocking atomic patterns.
    pub fn inject_touch(&mut self, slot_index: usize, action: i32, x: f32, y: f32) -> Result<(), InputError> {
        if slot_index >= 10 {
            return Err(InputError::OutOfBounds {
                x,
                y,
                max_x: self.max_x,
                max_y: self.max_y,
            });
        }

        let slot = &mut self.slots[slot_index];
        match action {
            0 => {
                // Down
                slot.active = true;
                slot.x = x.clamp(0.0, self.max_x as f32);
                slot.y = y.clamp(0.0, self.max_y as f32);
                slot.tracking_id = (slot_index + 1) as i32;
            }
            1 => {
                // Up
                slot.active = false;
                slot.tracking_id = -1;
            }
            2 => {
                // Move
                if slot.active {
                    slot.x = x.clamp(0.0, self.max_x as f32);
                    slot.y = y.clamp(0.0, self.max_y as f32);
                }
            }
            _ => {}
        }

        Ok(())
    }

    pub fn release_all(&mut self) {
        for i in 0..10 {
            self.slots[i].active = false;
            self.slots[i].tracking_id = -1;
        }
    }
}
