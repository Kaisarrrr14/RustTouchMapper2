use serde::{Deserialize, Serialize};
use std::env;
use std::fs;
use std::io::{BufRead, BufReader, Write};
use std::os::unix::net::{UnixListener, UnixStream};
use std::path::Path;
use std::process::Command as SysCommand;

const SOCKET_PATH: &str = "/data/local/tmp/rust_touch_mapper.sock";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum BackendMode {
Root,
Shizuku,
Stub,
}

impl BackendMode {
fn from_arg(val: &str) -> Self {
    match val {
        "root" => Self::Root,
        "shizuku" => Self::Shizuku,
        _ => Self::Stub,
    }
}
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TouchBinding {
pub key_code: u32,
pub x_norm: f32,
pub y_norm: f32,
pub mode: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Profile {
pub name: String,
pub bindings: Vec<TouchBinding>,
}

#[derive(Debug, Deserialize)]
#[serde(tag = "cmd", rename_all = "snake_case")]
enum Command {
Ping,
SetBackend { mode: String },
LoadProfile { path: String },
KeyEvent { key_code: u32, pressed: bool },
}

#[derive(Debug, Serialize)]
struct Response {
ok: bool,
message: String,
}

trait TouchInjector {
fn inject_down(&mut self, pointer_id: u32, x_norm: f32, y_norm: f32, screen_w: u32, screen_h: u32);
fn inject_up(&mut self, pointer_id: u32);
}

struct StubInjector;
impl TouchInjector for StubInjector {
fn inject_down(&mut self, pointer_id: u32, x_norm: f32, y_norm: f32, screen_w: u32, screen_h: u32) {
    let px = (x_norm * screen_w as f32) as u32;
    let py = (y_norm * screen_h as f32) as u32;
    println!("[STUB DOWN] id={pointer_id} px=({px},{py})");
}
fn inject_up(&mut self, pointer_id: u32) {
    println!("[STUB UP]   id={pointer_id}");
}
}

struct RootInjector;
impl TouchInjector for RootInjector {
fn inject_down(&mut self, _pointer_id: u32, x_norm: f32, y_norm: f32, screen_w: u32, screen_h: u32) {
    let px = (x_norm * screen_w as f32) as u32;
    let py = (y_norm * screen_h as f32) as u32;
    let cmd = format!("input motionevent DOWN {px} {py}");
    let _ = SysCommand::new("su").args(["-c", &cmd]).output();
}
fn inject_up(&mut self, _pointer_id: u32) {}
}

struct ShizukuInjector;
impl TouchInjector for ShizukuInjector {
fn inject_down(&mut self, _pointer_id: u32, x_norm: f32, y_norm: f32, screen_w: u32, screen_h: u32) {
    let px = (x_norm * screen_w as f32) as u32;
    let py = (y_norm * screen_h as f32) as u32;
    let _ = SysCommand::new("input")
        .args(["motionevent", "DOWN", &px.to_string(), &py.to_string()])
        .output();
}
fn inject_up(&mut self, _pointer_id: u32) {}
}

fn make_injector(mode: BackendMode) -> Box<dyn TouchInjector> {
match mode {
    BackendMode::Root => Box::new(RootInjector),
    BackendMode::Shizuku => Box::new(ShizukuInjector),
    BackendMode::Stub => Box::new(StubInjector),
}
}

fn validate_profile(profile: &Profile) -> Result<(), String> {
if profile.name.trim().is_empty() {
    return Err("Profile name cannot be empty".into());
}
for b in &profile.bindings {
    if !(0.0..=1.0).contains(&b.x_norm) || !(0.0..=1.0).contains(&b.y_norm) {
        return Err(format!("Coordinates out of range for key_code {}", b.key_code));
    }
}
Ok(())
}

fn handle_client(
stream: UnixStream,
profile: &mut Option<Profile>,
injector: &mut Box<dyn TouchInjector>,
) {
let mut reader = BufReader::new(&stream);
let mut writer = &stream;
let mut line = String::new();

if reader.read_line(&mut line).is_err() {
    return;
}

let resp = match serde_json::from_str::<Command>(line.trim()) {
    Ok(Command::Ping) => Response { ok: true, message: "pong".into() },
    Ok(Command::SetBackend { mode }) => {
        *injector = make_injector(BackendMode::from_arg(&mode));
        Response { ok: true, message: format!("backend set to {mode}") }
    }
    Ok(Command::LoadProfile { path }) => match fs::read_to_string(&path) {
        Ok(raw) => match serde_json::from_str::<Profile>(&raw) {
            Ok(parsed) => match validate_profile(&parsed) {
                Ok(()) => {
                    let count = parsed.bindings.len();
                    *profile = Some(parsed);
                    Response { ok: true, message: format!("loaded {count} bindings") }
                }
                Err(e) => Response { ok: false, message: e },
            },
            Err(e) => Response { ok: false, message: format!("JSON parse error: {e}") },
        },
        Err(e) => Response { ok: false, message: format!("Read error: {e}") },
    },
    Ok(Command::KeyEvent { key_code, pressed }) => {
        if let Some(active) = profile.as_ref() {
            if let Some(binding) = active.bindings.iter().find(|b| b.key_code == key_code) {
                if pressed {
                    injector.inject_down(key_code, binding.x_norm, binding.y_norm, 1080, 2400);
                } else {
                    injector.inject_up(key_code);
                }
                Response { ok: true, message: "injected".into() }
            } else {
                Response { ok: false, message: format!("no binding for key_code {key_code}") }
            }
        } else {
            Response { ok: false, message: "no profile loaded".into() }
        }
    }
    Err(e) => Response { ok: false, message: format!("Invalid command: {e}") },
};

let _ = writeln!(writer, "{}", serde_json::to_string(&resp).unwrap_or_default());
}

fn main() -> Result<(), Box<dyn std::error::Error>> {
if Path::new(SOCKET_PATH).exists() {
    let _ = fs::remove_file(SOCKET_PATH);
}

let mut backend_mode = BackendMode::Stub;
let args: Vec<String> = env::args().collect();
if let Some(pos) = args.iter().position(|a| a == "--backend") {
    if let Some(val) = args.get(pos + 1) {
        backend_mode = BackendMode::from_arg(val);
    }
}

let listener = UnixListener::bind(SOCKET_PATH)?;
println!("rust_touch_mapper_daemon listening on {SOCKET_PATH} (backend={backend_mode:?})");

let mut active_profile: Option<Profile> = None;
let mut injector = make_injector(backend_mode);

for stream in listener.incoming() {
    match stream {
        Ok(s) => handle_client(s, &mut active_profile, &mut injector),
        Err(e) => eprintln!("accept error: {e}"),
    }
}
Ok(())
}
