use crate::image_codec::{decode_image, image_for_android};
use crate::model::{Clip, DeviceInfo, MAX_PAYLOAD_BYTES};
use crate::settings;
use std::env;
use std::fs;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicU64, Ordering};
use std::thread;
use std::time::{Duration, Instant};

const REMOTE_TEXT: &str = "/data/local/tmp/adb_clip_text.txt";
const REMOTE_IMAGE: &str = "/data/local/tmp/adb_clip_image.bin";
const REMOTE_UPLOAD_TEXT: &str = "/data/local/tmp/adb_clip_upload_text.txt";
const REMOTE_UPLOAD_IMAGE: &str = "/data/local/tmp/adb_clip_upload_image.bin";
const HELPER: &str = "/data/local/tmp/adb_clip_sync";

#[derive(Debug)]
pub struct ProcessOutput {
    pub success: bool,
    pub timed_out: bool,
    pub exit_code: i32,
    pub stdout: String,
    pub stderr: String,
}

impl ProcessOutput {
    pub fn detail(&self) -> String {
        let detail = if self.stderr.trim().is_empty() {
            self.stdout.trim()
        } else {
            self.stderr.trim()
        };
        if detail.is_empty() {
            format!("ADB exited with code {}.", self.exit_code)
        } else {
            truncate(detail, 600)
        }
    }
}

/// Run a child with concurrent stdout/stderr readers and a hard timeout.
/// No ADB call is made on the Slint thread.
pub fn run_process(program: &Path, args: &[String], timeout: Duration) -> Result<ProcessOutput, String> {
    let mut command = Command::new(program);
    command
        .args(args)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        // CREATE_NO_WINDOW: ADB must not flash a console for every poll.
        command.creation_flags(0x0800_0000);
    }
    let mut child = command
        .spawn()
        .map_err(|error| format!("Could not start {}: {error}", program.display()))?;
    let mut stdout = child.stdout.take().ok_or_else(|| "Could not redirect stdout.".to_string())?;
    let mut stderr = child.stderr.take().ok_or_else(|| "Could not redirect stderr.".to_string())?;
    let stdout_reader = thread::spawn(move || {
        let mut bytes = Vec::new();
        let _ = stdout.read_to_end(&mut bytes);
        bytes
    });
    let stderr_reader = thread::spawn(move || {
        let mut bytes = Vec::new();
        let _ = stderr.read_to_end(&mut bytes);
        bytes
    });

    let started = Instant::now();
    let mut timed_out = false;
    let status = loop {
        match child.try_wait() {
            Ok(Some(status)) => break status,
            Ok(None) if started.elapsed() >= timeout => {
                timed_out = true;
                let _ = child.kill();
                break child.wait().map_err(|error| format!("Could not wait for ADB: {error}"))?;
            }
            Ok(None) => thread::sleep(Duration::from_millis(10)),
            Err(error) => {
                let _ = child.kill();
                let _ = child.wait();
                return Err(format!("Could not wait for ADB: {error}"));
            }
        }
    };
    let stdout = stdout_reader
        .join()
        .map(|bytes| String::from_utf8_lossy(&bytes).into_owned())
        .unwrap_or_default();
    let stderr = stderr_reader
        .join()
        .map(|bytes| String::from_utf8_lossy(&bytes).into_owned())
        .unwrap_or_default();
    let exit_code = status.code().unwrap_or(1);
    Ok(ProcessOutput {
        success: !timed_out && exit_code == 0,
        timed_out,
        exit_code,
        stdout,
        stderr,
    })
}

fn strings(values: &[&str]) -> Vec<String> {
    values.iter().map(|value| (*value).to_string()).collect()
}

fn truncate(value: &str, max_chars: usize) -> String {
    let mut chars = value.chars();
    let prefix: String = chars.by_ref().take(max_chars).collect();
    if chars.next().is_some() {
        format!("{prefix}...")
    } else {
        prefix
    }
}

pub struct AdbService {
    adb: PathBuf,
    tools_dir: PathBuf,
    bundled_tools: PathBuf,
    temp_counter: AtomicU64,
}

impl AdbService {
    pub fn new(configured_path: &str) -> Self {
        let adb = find_adb(configured_path).unwrap_or_else(|_| {
            if configured_path.trim().is_empty() {
                PathBuf::from("adb.exe")
            } else {
                PathBuf::from(configured_path.trim())
            }
        });
        let data = settings::data_directory();
        let tools_dir = data.join("tools");
        let executable_tools = env::current_exe()
            .ok()
            .and_then(|path| path.parent().map(|parent| parent.join("tools/windows-x64")))
            .unwrap_or_else(|| PathBuf::from("tools/windows-x64"));
        let bundled_tools = if executable_tools.is_dir() {
            executable_tools
        } else {
            PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../tools/windows-x64")
        };
        Self {
            adb,
            tools_dir,
            bundled_tools,
            temp_counter: AtomicU64::new(0),
        }
    }

    pub fn adb_path(&self) -> &Path {
        &self.adb
    }

    pub fn set_adb_path(&mut self, path: &str) {
        self.adb = if path.trim().is_empty() {
            find_adb("").unwrap_or_else(|_| PathBuf::from("adb.exe"))
        } else {
            PathBuf::from(path.trim())
        };
    }

    fn ensure_tools(&self) -> Result<(), String> {
        fs::create_dir_all(&self.tools_dir)
            .map_err(|error| format!("Could not create tools directory: {error}"))?;
        for name in [
            "adb.exe",
            "AdbWinApi.dll",
            "AdbWinUsbApi.dll",
            "libwinpthread-1.dll",
            "NOTICE.txt",
            "clip.jar",
            "clip",
            "CLIP-LICENSE.txt",
        ] {
            let source = self.bundled_tools.join(name);
            if !source.is_file() {
                continue;
            }
            let destination = self.tools_dir.join(name);
            if source != destination {
                fs::copy(&source, &destination).map_err(|error| {
                    format!("Could not copy bundled {name}: {error}")
                })?;
            }
        }
        Ok(())
    }

    pub fn install_helper(&self, serial: &str) -> Result<(), String> {
        self.ensure_tools()?;
        for (name, remote) in [("clip.jar", "/data/local/tmp/clip.jar"), ("clip", HELPER)] {
            let local = self.tools_dir.join(name);
            if !local.is_file() {
                return Err(format!("The bundled helper payload {name} is missing."));
            }
            self.push_file(serial, &local, remote, Duration::from_secs(15))?;
        }
        let output = self.run(
            serial,
            &strings(&["shell", "chmod", "755", HELPER]),
            Duration::from_secs(5),
        )?;
        if !output.success {
            return Err(format!("Could not make the Android helper executable: {}", output.detail()));
        }
        Ok(())
    }

    pub fn get_devices(&self) -> Result<Vec<DeviceInfo>, String> {
        let output = self.run("", &strings(&["devices", "-l"]), Duration::from_secs(6))?;
        if !output.success {
            return Err(format!("Could not query ADB devices: {}", output.detail()));
        }
        Ok(parse_devices(&output.stdout))
    }

    pub fn get_sdk_version(&self, serial: &str) -> u32 {
        let Ok(output) = self.run(
            serial,
            &strings(&["shell", "getprop", "ro.build.version.sdk"]),
            Duration::from_secs(5),
        ) else {
            return 0;
        };
        if output.success {
            output.stdout.trim().parse().unwrap_or(0)
        } else {
            0
        }
    }

    pub fn get_foreground_app(&self, serial: &str) -> String {
        for command in [
            &["dumpsys", "activity", "activities"][..],
            &["dumpsys", "window", "windows"][..],
            &["dumpsys", "window"][..],
        ] {
            let mut args = strings(&["-s", serial, "shell"]);
            // `run` adds -s for device commands; this branch is kept separate
            // below to avoid duplicating the serial argument.
            args.clear();
            let mut full = vec!["-s".to_string(), serial.to_string(), "shell".to_string()];
            full.extend(command.iter().map(|value| (*value).to_string()));
            if let Ok(output) = run_process(&self.adb, &full, Duration::from_secs(5)) {
                if output.success {
                    let package = extract_foreground_package(&output.stdout);
                    if !package.is_empty() {
                        return package;
                    }
                }
            }
        }
        "Unknown app".into()
    }

    fn run(&self, serial: &str, args: &[String], timeout: Duration) -> Result<ProcessOutput, String> {
        let mut full = Vec::new();
        if !serial.is_empty() {
            full.push("-s".to_string());
            full.push(serial.to_string());
        }
        full.extend_from_slice(args);
        run_process(&self.adb, &full, timeout)
    }

    pub fn read_clipboard(&self, serial: &str, install_helper: bool, sync_images: bool) -> Result<Clip, String> {
        let install_error = if install_helper {
            self.install_helper(serial).err()
        } else {
            None
        };
        match self.read_with_helper(serial) {
            Ok(clip) => return Ok(clip.filtered(sync_images)),
            Err(failure) if failure.method == "helper-v2" => return Err(failure.message),
            Err(failure) => {
                let sdk = self.get_sdk_version(serial);
                let direct = self.read_with_service(serial, sdk);
                return match direct {
                    Ok(clip) => Ok(clip.filtered(sync_images)),
                    Err(direct_failure) => {
                        let mut message = format!(
                            "Helper: {}; Direct ADB: {}",
                            failure.message, direct_failure.message
                        );
                        if let Some(install_error) = install_error {
                            message = format!("{install_error}; {message}");
                        }
                        Err(message)
                    }
                };
            }
        }
    }

    fn read_with_helper(&self, serial: &str) -> Result<Clip, ServiceError> {
        let output = self
            .run(serial, &strings(&["shell", HELPER]), Duration::from_secs(15))
            .map_err(|message| ServiceError::new("helper", message))?;
        let offset = find_protocol_offset(&output.stdout);
        let method = if offset.is_some() { "helper-v2" } else { "helper" };
        let parsed = offset.map(|at| HelperProtocol::parse(&output.stdout[at..]));
        let helper_error = if let Some(ref parsed) = parsed {
            !parsed.valid
        } else {
            !is_adb_startup_diagnostic(&output.stderr) || looks_like_helper_error(&output.stdout)
        };
        if !output.success || helper_error {
            let detail = parsed
                .as_ref()
                .filter(|value| value.has_error)
                .map(|value| value.error.clone())
                .filter(|value| !value.is_empty())
                .unwrap_or_else(|| output.detail());
            return Err(ServiceError::new(
                method,
                format!("The on-device clipboard helper is unavailable or failed: {detail}"),
            ));
        }
        let Some(_) = offset else {
            // Compatibility with the original v1 helper, which printed plain text.
            let text = output.stdout.trim_end_matches(['\r', '\n']).to_string();
            return Ok(Clip::from_text(text));
        };
        let parsed = parsed.expect("protocol offset implies parsed response");
        if !HelperProtocol::is_read_response(&parsed) {
            return Err(ServiceError::new(
                "helper-v2",
                "The Android helper returned an invalid clip response.",
            ));
        }
        let result = self.pull_helper_records(serial, &parsed.records);
        let _ = self.run(
            serial,
            &strings(&["shell", "rm", "-f", REMOTE_TEXT, REMOTE_IMAGE]),
            Duration::from_secs(3),
        );
        result.map_err(|message| ServiceError::new("helper-v2", message))
    }

    fn pull_helper_records(&self, serial: &str, records: &[HelperRecord]) -> Result<Clip, String> {
        let mut clip = Clip::empty();
        for record in records {
            let (remote, extension, is_image) = match record.kind {
                HelperRecordType::Text => (REMOTE_TEXT, "txt", false),
                HelperRecordType::Image => (REMOTE_IMAGE, "img", true),
                _ => continue,
            };
            let local = self.new_temp_path(extension)?;
            let pull_result = (|| {
                let output = self.run(
                    serial,
                    &strings(&["pull", remote, &local.to_string_lossy()]),
                    Duration::from_secs(20),
                )?;
                if !output.success || !local.is_file() {
                    return Err(if is_image {
                        "Could not pull the Android clipboard image.".to_string()
                    } else {
                        "Could not pull the Android clipboard text.".to_string()
                    });
                }
                let length = fs::metadata(&local)
                    .map_err(|error| format!("Could not inspect clipboard transfer: {error}"))?
                    .len();
                if length != record.size || length as usize > MAX_PAYLOAD_BYTES {
                    return Err("The Android clipboard transfer has an invalid size.".into());
                }
                let bytes = fs::read(&local)
                    .map_err(|error| format!("Could not read clipboard transfer: {error}"))?;
                if is_image {
                    clip.image = Some(decode_image(&bytes)?);
                } else {
                    let text = String::from_utf8(bytes)
                        .map_err(|_| "Android clipboard text is not valid UTF-8.".to_string())?;
                    clip.text = (!text.is_empty()).then(|| std::sync::Arc::from(text));
                }
                Ok(())
            })();
            let _ = fs::remove_file(&local);
            pull_result?;
        }
        Ok(clip)
    }

    fn read_with_service(&self, serial: &str, sdk: u32) -> Result<Clip, ServiceError> {
        if sdk == 0 {
            return Err(ServiceError::new(
                "ADB service",
                "Could not determine the Android SDK version for the direct ADB fallback.",
            ));
        }
        let call = make_clipboard_service_call(sdk as i32);
        let mut args = strings(&["shell"]);
        args.extend(call);
        let output = self
            .run(serial, &args, Duration::from_secs(10))
            .map_err(|message| ServiceError::new("ADB service", message))?;
        if output.timed_out {
            return Err(ServiceError::new(
                "ADB service",
                "ADB clipboard command timed out or could not start.",
            ));
        }
        if !output.success {
            return Err(ServiceError::new(
                "ADB service",
                format!("ADB clipboard command failed: {}", output.detail()),
            ));
        }
        if !is_adb_startup_diagnostic(&output.stderr) {
            return Err(ServiceError::new(
                "ADB service",
                format!("ADB clipboard command returned an error: {}", output.stderr.trim()),
            ));
        }
        let combined = format!("{}\n{}", output.stdout, output.stderr);
        let bytes = ParcelCodec::decode_service_output(&combined)
            .map_err(|message| ServiceError::new("ADB service", message))?;
        let parsed = ParcelCodec::parse_clipboard_response(&bytes, sdk as i32)
            .map_err(|message| ServiceError::new("ADB service", message))?;
        if parsed.empty {
            Ok(Clip::empty())
        } else {
            Ok(Clip::from_text(parsed.text))
        }
    }

    pub fn write_clipboard(&self, serial: &str, clip: &Clip, install_helper: bool) -> Result<(), String> {
        if clip.is_empty() {
            return Err("Empty clips are not written to the Android clipboard.".into());
        }
        if install_helper {
            self.install_helper(serial)?;
        }
        let has_text = clip.has_text();
        let has_image = clip.has_image();
        let image_bytes = if has_image {
            Some(image_for_android(clip.image.as_ref().expect("image checked"))?)
        } else {
            None
        };
        if image_bytes.as_ref().is_some_and(|bytes| bytes.is_empty() || bytes.len() > MAX_PAYLOAD_BYTES) {
            return Err("The clipboard image is empty or too large.".into());
        }
        let text_local = if has_text { Some(self.new_temp_path("txt")?) } else { None };
        let image_local = if has_image { Some(self.new_temp_path("img")?) } else { None };
        let result = (|| {
            if let (Some(path), true) = (&text_local, has_text) {
                fs::write(path, clip.text().as_bytes())
                    .map_err(|error| format!("Could not prepare clipboard text: {error}"))?;
            }
            if let (Some(path), Some(bytes)) = (&image_local, image_bytes.as_ref()) {
                fs::write(path, bytes)
                    .map_err(|error| format!("Could not prepare clipboard image: {error}"))?;
            }
            if let Some(path) = &text_local {
                self.push_file(serial, path, REMOTE_UPLOAD_TEXT, Duration::from_secs(20))?;
            }
            if let Some(path) = &image_local {
                self.push_file(serial, path, REMOTE_UPLOAD_IMAGE, Duration::from_secs(20))?;
            }
            let command = match (has_text, has_image) {
                (true, true) => format!(
                    "{HELPER} write-both {} {}",
                    shell_single_quote(REMOTE_UPLOAD_TEXT),
                    shell_single_quote(REMOTE_UPLOAD_IMAGE)
                ),
                (true, false) => format!(
                    "{HELPER} write-text {}",
                    shell_single_quote(REMOTE_UPLOAD_TEXT)
                ),
                (false, true) => format!(
                    "{HELPER} write-image {}",
                    shell_single_quote(REMOTE_UPLOAD_IMAGE)
                ),
                (false, false) => return Err("Empty clips are not written.".into()),
            };
            let output = self.run(serial, &strings(&["shell", &command]), Duration::from_secs(20))?;
            let offset = find_protocol_offset(&output.stdout);
            let parsed = offset.map(|at| HelperProtocol::parse(&output.stdout[at..]));
            if !output.success
                || parsed.as_ref().map_or(true, |value| !value.valid)
                || looks_like_helper_error(&output.stdout)
            {
                let detail = parsed
                    .as_ref()
                    .filter(|value| value.has_error)
                    .map(|value| value.error.clone())
                    .unwrap_or_else(|| output.detail());
                return Err(format!("The Android helper could not write the clipboard: {detail}"));
            }
            let expected = match (has_text, has_image) {
                (true, true) => "OK BOTH",
                (true, false) => "OK TEXT",
                (false, true) => "OK IMAGE",
                (false, false) => unreachable!(),
            };
            if !HelperProtocol::is_write_response(parsed.as_ref().expect("write response"), expected) {
                return Err("The Android helper returned an invalid or unexpected write response.".into());
            }
            Ok(())
        })();
        if let Some(path) = text_local {
            let _ = fs::remove_file(path);
        }
        if let Some(path) = image_local {
            let _ = fs::remove_file(path);
        }
        let _ = self.run(
            serial,
            &strings(&["shell", "rm", "-f", REMOTE_UPLOAD_TEXT, REMOTE_UPLOAD_IMAGE]),
            Duration::from_secs(3),
        );
        result
    }

    fn push_file(&self, serial: &str, local: &Path, remote: &str, timeout: Duration) -> Result<(), String> {
        if !local.is_file() {
            return Err(format!("The clipboard transfer file is missing: {}", local.display()));
        }
        let output = self.run(
            serial,
            &strings(&["push", &local.to_string_lossy(), remote]),
            timeout,
        )?;
        if !output.success {
            return Err(format!("Could not upload {remote}: {}", output.detail()));
        }
        Ok(())
    }

    fn new_temp_path(&self, extension: &str) -> Result<PathBuf, String> {
        let directory = self.tools_dir.join("temp");
        fs::create_dir_all(&directory)
            .map_err(|error| format!("Could not create transfer directory: {error}"))?;
        let counter = self.temp_counter.fetch_add(1, Ordering::Relaxed);
        Ok(directory.join(format!(
            "clip-{}-{counter}.{extension}",
            std::process::id()
        )))
    }
}

pub fn find_adb(configured_path: &str) -> Result<PathBuf, String> {
    let configured = configured_path.trim();
    if !configured.is_empty() && Path::new(configured).is_file() {
        return Ok(PathBuf::from(configured));
    }
    let data_bundled = settings::data_directory().join("tools/adb.exe");
    if data_bundled.is_file() {
        return Ok(data_bundled);
    }
    if let Ok(executable) = env::current_exe() {
        if let Some(parent) = executable.parent() {
            let bundled = parent.join("tools/windows-x64/adb.exe");
            if bundled.is_file() {
                return Ok(bundled);
            }
        }
    }
    for variable in ["ANDROID_HOME", "ANDROID_SDK_ROOT"] {
        if let Some(root) = env::var_os(variable) {
            let candidate = PathBuf::from(root).join("platform-tools/adb.exe");
            if candidate.is_file() {
                return Ok(candidate);
            }
        }
    }
    if let Some(path) = env::var_os("PATH") {
        for directory in env::split_paths(&path) {
            let candidate = directory.join(if cfg!(windows) { "adb.exe" } else { "adb" });
            if candidate.is_file() {
                return Ok(candidate);
            }
        }
    }
    Err("ADB was not found. Use Settings to select adb.exe.".into())
}

#[derive(Debug)]
struct ServiceError {
    method: &'static str,
    message: String,
}

impl ServiceError {
    fn new(method: &'static str, message: impl Into<String>) -> Self {
        Self {
            method,
            message: message.into(),
        }
    }
}

pub fn parse_devices(output: &str) -> Vec<DeviceInfo> {
    let mut devices = Vec::new();
    let mut header_seen = false;
    for raw in output.replace('\r', "").lines() {
        let line = raw.trim();
        if !header_seen {
            if line.contains("List of devices attached") {
                header_seen = true;
            }
            continue;
        }
        if line.is_empty() {
            continue;
        }
        let split = line.find(['\t', ' ']);
        let Some(split) = split.filter(|position| *position > 0) else {
            continue;
        };
        let serial = &line[..split];
        let rest = line[split + 1..].trim_start();
        let state_end = rest.find(['\t', ' ']);
        let state = state_end.map_or(rest, |end| &rest[..end]);
        if !matches!(state, "device" | "unauthorized" | "offline" | "unknown") {
            continue;
        }
        let model = line
            .find("model:")
            .map(|at| {
                let value = &line[at + 6..];
                value.find(' ').map_or(value, |end| &value[..end])
            })
            .unwrap_or("")
            .to_string();
        let product = line
            .find("product:")
            .map(|at| {
                let value = &line[at + 8..];
                value.find(' ').map_or(value, |end| &value[..end])
            })
            .unwrap_or("")
            .to_string();
        devices.push(DeviceInfo {
            serial: serial.to_string(),
            state: state.to_string(),
            model,
            product,
        });
    }
    devices
}

pub fn make_clipboard_service_call(sdk: i32) -> Vec<String> {
    if sdk <= 0 {
        return Vec::new();
    }
    let mut call = strings(&["service", "call", "clipboard"]);
    if sdk <= 8 {
        call.extend(strings(&["2", "s16", "com.android.shell"]));
    } else if sdk == 9 {
        call.extend(strings(&["3", "s16", "com.android.shell"]));
    } else if sdk <= 11 {
        call.extend(strings(&["3", "s16", "com.android.shell", "i32", "0"]));
    } else if sdk <= 13 {
        call.extend(strings(&["4", "s16", "com.android.shell", "i32", "0"]));
    } else {
        call.extend(strings(&[
            "4", "s16", "com.android.shell", "s16", "", "i32", "0", "i32", "0",
        ]));
    }
    call
}

pub fn shell_single_quote(value: &str) -> String {
    format!("'{}'", value.replace('\'', "'\\''"))
}

pub fn is_package_name(value: &str) -> bool {
    let bytes = value.as_bytes();
    if bytes.len() < 3 || bytes.first() == Some(&b'.') || bytes.last() == Some(&b'.') {
        return false;
    }
    let mut has_dot = false;
    let mut segment_start = 0;
    for index in 0..=bytes.len() {
        if index != bytes.len() && bytes[index] != b'.' {
            continue;
        }
        if index == segment_start {
            return false;
        }
        if !bytes[segment_start].is_ascii_alphabetic() && bytes[segment_start] != b'_' {
            return false;
        }
        if !bytes[segment_start..index]
            .iter()
            .all(|byte| byte.is_ascii_alphanumeric() || *byte == b'_')
        {
            return false;
        }
        if index != bytes.len() {
            has_dot = true;
            segment_start = index + 1;
        }
    }
    has_dot
}

pub fn package_from_activity_line(line: &str) -> String {
    let bytes = line.as_bytes();
    let mut search_from = 0;
    while let Some(relative) = line[search_from..].find('/') {
        let slash = search_from + relative;
        let mut start = slash;
        while start > 0 {
            let byte = bytes[start - 1];
            if !(byte.is_ascii_alphanumeric() || matches!(byte, b'_' | b'.' | b'$')) {
                break;
            }
            start -= 1;
        }
        let candidate = &line[start..slash];
        if is_package_name(candidate) {
            return candidate.to_string();
        }
        search_from = slash + 1;
    }
    String::new()
}

pub fn extract_foreground_package(output: &str) -> String {
    const MARKERS: &[&str] = &[
        "mResumedActivity",
        "topResumedActivity",
        "mFocusedApp",
        "mCurrentFocus",
        "mFocusedActivity",
        "mLastPausedActivity",
    ];
    for marker in MARKERS {
        let mut search_from = 0;
        while let Some(relative) = output[search_from..].find(marker) {
            let at = search_from + relative;
            let end = output[at..].find('\n').map_or(output.len(), |end| at + end);
            let package = package_from_activity_line(&output[at..end]);
            if !package.is_empty() {
                return package;
            }
            search_from = at + marker.len();
        }
    }
    String::new()
}

pub fn is_adb_startup_diagnostic(error: &str) -> bool {
    let message = error.trim().to_lowercase();
    if message.is_empty() {
        return true;
    }
    let mut found = false;
    for raw in message.lines() {
        let line = raw.trim();
        if line.is_empty() {
            continue;
        }
        if !line.contains("daemon started successfully")
            && !line.contains("daemon already running")
            && !line.contains("adb server version")
        {
            return false;
        }
        found = true;
    }
    found
}

pub fn looks_like_helper_error(output: &str) -> bool {
    let message = output.trim().to_lowercase();
    if [
        "unknown package",
        "permission denied",
        "securityexception",
        "not found",
        "no such file or directory",
        "failed to connect",
        "error",
    ]
    .contains(&message.as_str())
    {
        return true;
    }
    message.contains("exception")
        || message.contains("java.lang.")
        || message.contains("android.os.")
        || output.contains("\n\tat ")
        || output.contains("\nat ")
}

pub fn is_usb_authorization_error(text: &str) -> bool {
    let value = text.to_lowercase();
    value.contains("unauthorized")
        || value.contains("offline")
        || value.contains("no permissions")
        || value.contains("permission denied")
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum HelperRecordType {
    Text,
    Image,
    Empty,
    Error,
    Ok,
    Version,
}

#[derive(Clone, Debug)]
pub struct HelperRecord {
    pub kind: HelperRecordType,
    pub size: u64,
    pub message: String,
}

#[derive(Clone, Debug)]
pub struct HelperProtocolResult {
    pub valid: bool,
    pub has_error: bool,
    pub error: String,
    pub records: Vec<HelperRecord>,
}

pub struct HelperProtocol;

impl HelperProtocol {
    pub const PREFIX: &'static str = "ADB_CLIP_V2 ";

    pub fn parse(output: &str) -> HelperProtocolResult {
        let mut records = Vec::new();
        let mut has_error = false;
        let mut error = String::new();
        let mut valid = true;
        for raw in output.split('\n') {
            let line = raw.trim_end_matches('\r');
            if line.is_empty() {
                continue;
            }
            let Some(body) = line.strip_prefix(Self::PREFIX) else {
                valid = false;
                break;
            };
            if body == "EMPTY" {
                records.push(HelperRecord { kind: HelperRecordType::Empty, size: 0, message: String::new() });
            } else if matches!(body, "OK TEXT" | "OK IMAGE" | "OK BOTH") {
                records.push(HelperRecord { kind: HelperRecordType::Ok, size: 0, message: body.to_string() });
            } else if body == "VERSION 2" {
                records.push(HelperRecord { kind: HelperRecordType::Version, size: 0, message: body.to_string() });
            } else if let Some(message) = body.strip_prefix("ERROR ") {
                has_error = true;
                error = message.to_string();
                records.push(HelperRecord { kind: HelperRecordType::Error, size: 0, message: error.clone() });
            } else {
                let Some(space) = body.find(' ') else {
                    valid = false;
                    break;
                };
                if space == 0 {
                    valid = false;
                    break;
                }
                let kind = match &body[..space] {
                    "TEXT" => HelperRecordType::Text,
                    "IMAGE" => HelperRecordType::Image,
                    _ => {
                        valid = false;
                        break;
                    }
                };
                let Ok(size) = parse_size(&body[space + 1..]) else {
                    valid = false;
                    break;
                };
                records.push(HelperRecord { kind, size, message: String::new() });
            }
        }
        HelperProtocolResult {
            valid: valid && !records.is_empty() && !has_error,
            has_error,
            error,
            records,
        }
    }

    pub fn is_read_response(result: &HelperProtocolResult) -> bool {
        if !result.valid || result.has_error || result.records.is_empty() {
            return false;
        }
        let mut value_records = 0;
        let mut saw_empty = false;
        let mut saw_text = false;
        let mut saw_image = false;
        for record in &result.records {
            if record.kind == HelperRecordType::Empty {
                saw_empty = true;
                continue;
            }
            if !matches!(record.kind, HelperRecordType::Text | HelperRecordType::Image) {
                return false;
            }
            value_records += 1;
            if record.kind == HelperRecordType::Text {
                if saw_text {
                    return false;
                }
                saw_text = true;
            } else {
                if saw_image {
                    return false;
                }
                saw_image = true;
            }
        }
        if saw_empty {
            return result.records.len() == 1 && value_records == 0;
        }
        value_records == result.records.len() && (1..=2).contains(&value_records) && (saw_text || saw_image)
    }

    pub fn is_write_response(result: &HelperProtocolResult, expected: &str) -> bool {
        result.valid
            && !result.has_error
            && result.records.len() == 1
            && result.records[0].kind == HelperRecordType::Ok
            && result.records[0].message == expected
    }
}

pub fn find_protocol_offset(output: &str) -> Option<usize> {
    let mut offset = 0;
    while offset <= output.len() {
        if output[offset..].starts_with(HelperProtocol::PREFIX) {
            return Some(offset);
        }
        let Some(newline) = output[offset..].find('\n') else {
            break;
        };
        offset += newline + 1;
    }
    None
}

fn parse_size(value: &str) -> Result<u64, ()> {
    if value.is_empty() || !value.bytes().all(|byte| byte.is_ascii_digit()) {
        return Err(());
    }
    let mut size = 0u64;
    for digit in value.bytes().map(|byte| (byte - b'0') as u64) {
        size = size.checked_mul(10).and_then(|v| v.checked_add(digit)).ok_or(())?;
    }
    if size as usize > MAX_PAYLOAD_BYTES {
        return Err(());
    }
    Ok(size)
}

#[derive(Debug)]
pub struct ParcelReadResult {
    pub empty: bool,
    pub text: String,
}

struct ParcelReader<'a> {
    bytes: &'a [u8],
    position: usize,
}

impl<'a> ParcelReader<'a> {
    fn new(bytes: &'a [u8]) -> Self {
        Self { bytes, position: 0 }
    }

    fn remaining(&self) -> usize {
        self.bytes.len().saturating_sub(self.position)
    }

    fn read_u32(&mut self) -> Result<u32, String> {
        if self.remaining() < 4 {
            return Err("Unexpected end of Parcel.".into());
        }
        let at = self.position;
        self.position += 4;
        Ok(u32::from_le_bytes(self.bytes[at..at + 4].try_into().expect("four bytes")))
    }

    fn read_i32(&mut self) -> Result<i32, String> {
        Ok(self.read_u32()? as i32)
    }

    fn skip(&mut self, count: usize) -> Result<(), String> {
        if count > self.remaining() {
            return Err("Unexpected end of Parcel.".into());
        }
        self.position += count;
        Ok(())
    }

    fn read_string16(&mut self) -> Result<Option<String>, String> {
        let length = self.read_i32()?;
        if length == -1 {
            return Ok(None);
        }
        if length < 0 {
            return Err("Invalid UTF-16 string length in Parcel.".into());
        }
        let length = length as usize;
        let data_bytes = length.checked_mul(2).ok_or_else(|| "Invalid UTF-16 string length.".to_string())?;
        if data_bytes > self.remaining() {
            return Err("Invalid UTF-16 string length in Parcel.".into());
        }
        let padded = align4(data_bytes + 2)?;
        if padded > self.remaining() {
            return Err("Truncated UTF-16 string in Parcel.".into());
        }
        let mut units = Vec::with_capacity(length);
        for index in 0..length {
            let at = self.position + index * 2;
            units.push(u16::from_le_bytes([self.bytes[at], self.bytes[at + 1]]));
        }
        self.position += data_bytes;
        self.skip(padded - data_bytes)?;
        String::from_utf16(&units).map(Some).map_err(|_| "Invalid UTF-16 string in Parcel.".into())
    }

    fn read_string8(&mut self) -> Result<Option<String>, String> {
        let length = self.read_i32()?;
        if length == -1 {
            return Ok(None);
        }
        if length < 0 || length as usize > self.remaining() {
            return Err("Invalid UTF-8 string length in Parcel.".into());
        }
        let length = length as usize;
        let padded = align4(length + 1)?;
        if padded > self.remaining() {
            return Err("Truncated UTF-8 string in Parcel.".into());
        }
        let value = decode_modified_utf8(&self.bytes[self.position..self.position + length])?;
        self.position += length;
        self.skip(padded - length)?;
        Ok(Some(value))
    }

    fn skip_string_list(&mut self) -> Result<bool, String> {
        let count = self.read_i32()?;
        if count == -1 {
            return Ok(false);
        }
        if count < 0 || count > 4096 {
            return Err("Invalid string list in Parcel.".into());
        }
        let mut has_plain_text = false;
        for _ in 0..count {
            if self.read_string16()?.as_deref() == Some("text/plain") {
                has_plain_text = true;
            }
        }
        Ok(has_plain_text)
    }

    fn skip_bundle(&mut self) -> Result<(), String> {
        let length = self.read_i32()?;
        if length == -1 || length == 0 {
            return Ok(());
        }
        if length < 0 || length as usize > self.remaining() || length % 4 != 0 {
            return Err("Invalid bundle length in Parcel.".into());
        }
        let magic = self.read_u32()?;
        if !matches!(magic, 0x4c44_4e42 | 0x4c44_4e44) {
            return Err("Invalid bundle magic in Parcel.".into());
        }
        self.skip(length as usize)
    }

    fn read_char_sequence(&mut self, utf8_string: bool) -> Result<String, String> {
        let kind = self.read_i32()?;
        if !matches!(kind, 0 | 1) {
            return Err("Unknown CharSequence kind in Parcel.".into());
        }
        let value = if utf8_string {
            self.read_string8()?
        } else {
            self.read_string16()?
        };
        if kind == 0 {
            return Err("Styled clipboard text requires the device helper.".into());
        }
        Ok(value.unwrap_or_default())
    }
}

fn align4(value: usize) -> Result<usize, String> {
    value.checked_add(3).map(|value| value & !3).ok_or_else(|| "Parcel size overflow.".into())
}

fn decode_modified_utf8(data: &[u8]) -> Result<String, String> {
    let mut units = Vec::with_capacity(data.len());
    let mut at = 0;
    while at < data.len() {
        let first = data[at];
        at += 1;
        let unit = if first & 0x80 == 0 {
            first as u32
        } else if first & 0xe0 == 0xc0 {
            if at >= data.len() || data[at] & 0xc0 != 0x80 {
                return Err("Invalid modified UTF-8 string in Parcel.".into());
            }
            let unit = (((first & 0x1f) as u32) << 6) | (data[at] & 0x3f) as u32;
            at += 1;
            if unit < 0x80 && unit != 0 {
                return Err("Invalid modified UTF-8 string in Parcel.".into());
            }
            unit
        } else if first & 0xf0 == 0xe0 {
            if at + 1 >= data.len() || data[at] & 0xc0 != 0x80 || data[at + 1] & 0xc0 != 0x80 {
                return Err("Invalid modified UTF-8 string in Parcel.".into());
            }
            let unit = (((first & 0x0f) as u32) << 12)
                | (((data[at] & 0x3f) as u32) << 6)
                | (data[at + 1] & 0x3f) as u32;
            at += 2;
            if unit < 0x800 {
                return Err("Invalid modified UTF-8 string in Parcel.".into());
            }
            unit
        } else {
            return Err("Invalid modified UTF-8 string in Parcel.".into());
        };
        if unit > u16::MAX as u32 {
            return Err("Invalid modified UTF-16 unit in Parcel.".into());
        }
        units.push(unit as u16);
    }
    String::from_utf16(&units).map_err(|_| "Invalid UTF-16 surrogate pair in Parcel.".into())
}

pub struct ParcelCodec;

impl ParcelCodec {
    pub fn decode_service_output(output: &str) -> Result<Vec<u8>, String> {
        let mut result = Vec::new();
        for line in output.replace('\r', "").lines() {
            let bytes = line.as_bytes();
            let colon = line.find(':');
            let offset = line.find("0x");
            let parcel = line.find("Parcel(");
            let at = if let (Some(colon), Some(offset)) = (colon, offset) {
                if offset < colon { Some(colon + 1) } else { parcel.map(|at| at + 7) }
            } else {
                parcel.map(|at| at + 7)
            };
            let Some(mut at) = at else { continue };
            for _ in 0..4 {
                let Some(word) = try_read_hex_word(bytes, &mut at) else { break };
                result.extend_from_slice(&word.to_le_bytes());
                if result.len() > 4 * 1024 * 1024 {
                    return Err("ADB clipboard response is too large.".into());
                }
            }
        }
        if result.is_empty() {
            Err("ADB returned no readable Parcel data.".into())
        } else {
            Ok(result)
        }
    }

    pub fn parse_clipboard_response(bytes: &[u8], sdk: i32) -> Result<ParcelReadResult, String> {
        let mut reader = ParcelReader::new(bytes);
        let exception = reader.read_i32()?;
        if exception != 0 {
            let message = reader.read_string16()?.unwrap_or_default();
            return Err(if message.is_empty() {
                "Android clipboard service rejected the read".into()
            } else {
                format!("Android clipboard service rejected the read: {message}")
            });
        }
        let has_clip = reader.read_i32()?;
        if has_clip == 0 {
            return Ok(ParcelReadResult { empty: true, text: String::new() });
        }
        if has_clip != 1 {
            return Err("Invalid ClipData presence marker in ADB response.".into());
        }
        reader.read_char_sequence(sdk >= 11)?;
        if !reader.skip_string_list()? {
            return Err("Clipboard does not contain plain text; use the device helper for this clip.".into());
        }
        reader.skip_bundle()?;
        if sdk >= 9 {
            reader.skip(8)?;
        }
        if sdk >= 12 {
            reader.skip(4)?;
            reader.skip(4)?;
            reader.skip_bundle()?;
        }
        let has_icon = reader.read_u32()?;
        if has_icon != 0 {
            return Err("Clipboard contains an icon; use the device helper for this clip.".into());
        }
        let item_count = reader.read_u32()?;
        if item_count > 4096 {
            return Err("Invalid ClipData item count.".into());
        }
        if item_count == 0 {
            return Ok(ParcelReadResult { empty: true, text: String::new() });
        }
        let text = reader.read_char_sequence(sdk >= 11)?;
        Ok(ParcelReadResult { empty: text.is_empty(), text })
    }
}

fn try_read_hex_word(line: &[u8], at: &mut usize) -> Option<u32> {
    while *at < line.len() && matches!(line[*at], b' ' | b'\t') {
        *at += 1;
    }
    if *at + 8 > line.len() {
        return None;
    }
    if *at + 8 < line.len() && !matches!(line[*at + 8], b' ' | b'\t' | b'\r' | b'\'' | b')') {
        return None;
    }
    let mut value = 0u32;
    for index in 0..8 {
        let digit = (line[*at + index] as char).to_digit(16)?;
        value = (value << 4) | digit;
    }
    *at += 8;
    Some(value)
}
