use adb_clipboard_sync::adb::*;
use adb_clipboard_sync::image_codec::{decode_image, encode_png};
use adb_clipboard_sync::model::*;
use adb_clipboard_sync::settings::Settings;
use std::sync::Arc;

fn text(value: &str) -> Clip {
    Clip::from_text(value)
}

#[test]
fn clip_content_and_change_detection() {
    let empty = Clip::empty();
    let value = text("line one\nline two: مرحبا");
    assert!(empty.is_empty());
    assert!(value.has_content());
    assert!(value.same_content(&value.clone()));
    let mut changed = value.clone();
    changed.text = Some(Arc::from("changed"));
    assert!(!value.same_content(&changed));

    let image = Image::new(1, 1, vec![0, 1, 2, 255], vec![9, 8, 7]).unwrap();
    let mut both = value.clone();
    both.image = Some(image);
    assert!(both.has_content());
    assert!(both.same_content(&both.clone()));
    let mut different = both.clone();
    different.image.as_mut().unwrap().rgba = Arc::from([0, 1, 9, 255]);
    assert!(!both.same_content(&different));
    assert!(both.filtered(false).image.is_none());
}

#[test]
fn clipboard_history_deduplicates_searches_and_restores() {
    let mut history = ClipboardHistory::default();
    history.push(ClipSource::Windows, Clip::empty());
    assert!(history.is_empty());

    let first = text("Hello from Windows");
    history.push(ClipSource::Windows, first.clone());
    history.push(ClipSource::Android, first.clone());
    assert_eq!(history.len(), 1, "equal clips must be de-duplicated");
    assert_eq!(history.items()[0].source, "Windows · text");

    history.push(ClipSource::Android, text("Pixel screenshot"));
    assert_eq!(history.len(), 2);
    assert_eq!(history.items_matching("pixel").len(), 1);
    assert_eq!(history.items_matching("android").len(), 1);
    assert!(history.items_matching("not present").is_empty());

    let newest_id = history.items()[0].id.clone();
    assert_eq!(history.get(&newest_id).unwrap().text(), "Pixel screenshot");
    history.clear();
    assert!(history.is_empty());
    assert!(history.get(&newest_id).is_none());
}

#[test]
fn clipboard_history_is_bounded_and_keeps_ids_unique_after_clear() {
    let mut history = ClipboardHistory::default();
    for index in 0..(CLIPBOARD_HISTORY_LIMIT + 3) {
        history.push(ClipSource::Windows, text(&format!("clip {index}")));
    }
    assert_eq!(history.len(), CLIPBOARD_HISTORY_LIMIT);
    assert_eq!(history.items()[0].label, "clip 22");

    let old_id = history.items().last().unwrap().id.clone();
    history.clear();
    history.push(ClipSource::Windows, text("new clip"));
    assert_ne!(history.items()[0].id, old_id);
}

#[test]
fn sync_planner_prioritizes_windows_and_never_auto_clears() {
    let windows = text("Windows");
    let android = text("Android");
    let mut baseline = SyncBaseline::default();
    let changes = SyncPlanner::get_changes(&baseline, &windows, &android);
    assert!(changes.first_sight && !changes.windows && !changes.android);
    assert_eq!(
        SyncPlanner::choose_action(changes, &baseline, &windows, &android, false, false),
        SyncAction::PullAndroid
    );
    baseline.has_android = true;
    baseline.android = android.clone();
    baseline.has_windows = true;
    baseline.windows = windows.clone();
    let new_windows = text("Windows changed");
    let changes = SyncPlanner::get_changes(&baseline, &new_windows, &android);
    assert!(changes.windows && !changes.android);
    assert_eq!(
        SyncPlanner::choose_action(changes, &baseline, &new_windows, &android, false, false),
        SyncAction::PushWindows
    );
    let new_android = text("Android changed");
    let changes = SyncPlanner::get_changes(&baseline, &new_windows, &new_android);
    assert!(changes.windows && changes.android);
    assert_eq!(
        SyncPlanner::choose_action(changes, &baseline, &new_windows, &new_android, false, false),
        SyncAction::PushWindows
    );
    assert_eq!(
        SyncPlanner::choose_action(changes, &baseline, &new_windows, &new_android, false, true),
        SyncAction::PullAndroid
    );
    let changes = SyncPlanner::get_changes(&baseline, &Clip::empty(), &android);
    assert!(changes.windows);
    assert_eq!(
        SyncPlanner::choose_action(changes, &baseline, &Clip::empty(), &android, false, false),
        SyncAction::None
    );
}

#[test]
fn helper_protocol_accepts_only_bounded_records() {
    let parsed = HelperProtocol::parse("ADB_CLIP_V2 TEXT 12\r\nADB_CLIP_V2 IMAGE 6\r\n");
    assert!(parsed.valid);
    assert!(HelperProtocol::is_read_response(&parsed));
    assert_eq!(parsed.records.len(), 2);
    assert!(!HelperProtocol::is_read_response(&HelperProtocol::parse(
        "ADB_CLIP_V2 TEXT 1\nADB_CLIP_V2 TEXT 2\n"
    )));
    assert!(!HelperProtocol::is_read_response(&HelperProtocol::parse(
        "ADB_CLIP_V2 EMPTY\nADB_CLIP_V2 TEXT 1\n"
    )));
    assert!(HelperProtocol::is_write_response(
        &HelperProtocol::parse("ADB_CLIP_V2 OK BOTH\n"),
        "OK BOTH"
    ));
    assert!(!HelperProtocol::is_write_response(
        &HelperProtocol::parse("ADB_CLIP_V2 OK TEXT\n"),
        "OK BOTH"
    ));
    assert!(HelperProtocol::parse("ADB_CLIP_V2 EMPTY\n").valid);
    assert!(HelperProtocol::parse("ADB_CLIP_V2 VERSION 2\n").valid);
    let error = HelperProtocol::parse("ADB_CLIP_V2 ERROR denied\n");
    assert!(!error.valid && error.has_error && error.error == "denied");
    for invalid in [
        "ordinary clipboard text\n",
        "ADB_CLIP_V2 TEXT nope\n",
        "ADB_CLIP_V2 IMAGE -1\n",
        "ADB_CLIP_V2 IMAGE 18000000\n",
        "ADB_CLIP_V2 IMAGE 999999999999999999999999\n",
        "ADB_CLIP_V2 TEXT 1\nunknown\n",
    ] {
        assert!(!HelperProtocol::parse(invalid).valid, "accepted {invalid}");
    }
}

#[test]
fn adb_helpers_match_legacy_protocol() {
    assert_eq!(
        make_clipboard_service_call(8).join(" "),
        "service call clipboard 2 s16 com.android.shell"
    );
    assert_eq!(
        make_clipboard_service_call(9).join(" "),
        "service call clipboard 3 s16 com.android.shell"
    );
    assert_eq!(
        make_clipboard_service_call(10).join(" "),
        "service call clipboard 3 s16 com.android.shell i32 0"
    );
    assert_eq!(
        make_clipboard_service_call(12).join(" "),
        "service call clipboard 4 s16 com.android.shell i32 0"
    );
    assert_eq!(
        make_clipboard_service_call(14).join(" "),
        "service call clipboard 4 s16 com.android.shell s16  i32 0 i32 0"
    );
    assert!(make_clipboard_service_call(0).is_empty());
    assert_eq!(shell_single_quote("a'b"), "'a'\\''b'");
    assert_eq!(shell_single_quote("line1\nline2"), "'line1\nline2'");
    assert_eq!(
        extract_foreground_package("mResumedActivity: ActivityRecord{abc u0 com.example.app/.Main}"),
        "com.example.app"
    );
    assert_eq!(extract_foreground_package("mResumedActivity: null"), "");
    let devices = parse_devices(
        "List of devices attached\nabc123\tdevice product:sdk model:Pixel_8\ndef456\tunauthorized\n",
    );
    assert_eq!(devices.len(), 2);
    assert!(devices[0].is_online());
    assert_eq!(devices[0].model, "Pixel_8");
    assert!(!devices[1].is_online());
}

#[test]
fn settings_round_trip_and_normalization() {
    let path = std::env::temp_dir().join(format!("adb-clip-settings-{}.ini", std::process::id()));
    let mut settings = Settings {
        adb_path: "  C:\\Android\\adb.exe  ".into(),
        interval_ms: 10,
        auto_start: true,
        install_helper: false,
        sync_images: true,
    };
    settings.normalize();
    assert_eq!(settings.interval_ms, 500);
    settings.save_to(&path).unwrap();
    let loaded = Settings::load_from(&path).unwrap();
    assert_eq!(loaded.adb_path, "C:\\Android\\adb.exe");
    assert_eq!(loaded.interval_ms, 500);
    assert!(loaded.auto_start);
    assert!(!loaded.install_helper);
    let _ = std::fs::remove_file(path);
}

#[test]
fn png_codec_round_trip() {
    let image = Image::new(2, 1, vec![255, 0, 0, 255, 0, 255, 0, 128], Vec::new()).unwrap();
    let encoded = encode_png(&image).unwrap();
    let decoded = decode_image(&encoded).unwrap();
    assert_eq!(decoded.rgba.as_ref(), image.rgba.as_ref());
    assert_eq!(decoded.width, 2);
}

fn put32(bytes: &mut Vec<u8>, value: u32) {
    bytes.extend_from_slice(&value.to_le_bytes());
}

fn put64(bytes: &mut Vec<u8>, value: u64) {
    put32(bytes, value as u32);
    put32(bytes, (value >> 32) as u32);
}

fn pad4(bytes: &mut Vec<u8>) {
    while bytes.len() % 4 != 0 {
        bytes.push(0);
    }
}

fn put16(bytes: &mut Vec<u8>, value: &str) {
    let units: Vec<u16> = value.encode_utf16().collect();
    put32(bytes, units.len() as u32);
    for unit in units {
        bytes.extend_from_slice(&unit.to_le_bytes());
    }
    bytes.extend_from_slice(&[0, 0]);
    pad4(bytes);
}

fn put8(bytes: &mut Vec<u8>, value: &[u8]) {
    put32(bytes, value.len() as u32);
    bytes.extend_from_slice(value);
    bytes.push(0);
    pad4(bytes);
}

fn put_char16(bytes: &mut Vec<u8>, value: &str) {
    put32(bytes, 1);
    put16(bytes, value);
}

fn put_char8(bytes: &mut Vec<u8>, value: &[u8]) {
    put32(bytes, 1);
    put8(bytes, value);
}

fn modified_utf8(value: &str) -> Vec<u8> {
    let mut output = Vec::new();
    for unit in value.encode_utf16() {
        let unit = unit as u32;
        if unit < 0x80 {
            output.push(unit as u8);
        } else if unit < 0x800 {
            output.push((0xc0 | (unit >> 6)) as u8);
            output.push((0x80 | (unit & 0x3f)) as u8);
        } else {
            output.push((0xe0 | (unit >> 12)) as u8);
            output.push((0x80 | ((unit >> 6) & 0x3f)) as u8);
            output.push((0x80 | (unit & 0x3f)) as u8);
        }
    }
    output
}

fn make_clip(sdk: i32, label: &str, value: &str, mime: &str) -> Vec<u8> {
    let mut bytes = Vec::new();
    put32(&mut bytes, 0);
    put32(&mut bytes, 1);
    if sdk >= 11 {
        put_char8(&mut bytes, label.as_bytes());
    } else {
        put_char16(&mut bytes, label);
    }
    put32(&mut bytes, 1);
    put16(&mut bytes, mime);
    put32(&mut bytes, 0xffff_ffff);
    if sdk >= 9 {
        put64(&mut bytes, 0);
    }
    if sdk >= 12 {
        put32(&mut bytes, 0);
        put32(&mut bytes, 0);
        put32(&mut bytes, 0xffff_ffff);
    }
    put32(&mut bytes, 0);
    put32(&mut bytes, 1);
    if sdk >= 11 {
        put_char8(&mut bytes, &modified_utf8(value));
    } else {
        put_char16(&mut bytes, value);
    }
    bytes
}

fn dump(bytes: &[u8]) -> String {
    let mut output = String::from("Result: Parcel(\n");
    for at in (0..bytes.len()).step_by(16) {
        output.push_str(&format!("0x{at:08x}: "));
        for index in (at..(at + 16).min(bytes.len())).step_by(4) {
            let mut word = [0u8; 4];
            for (offset, value) in bytes[index..(index + 4).min(bytes.len())].iter().enumerate() {
                word[offset] = *value;
            }
            output.push_str(&format!("{:08x} ", u32::from_le_bytes(word)));
        }
        output.push_str("'................'\n");
    }
    output.push(')');
    output
}

#[test]
fn parcel_codec_reads_text_without_metadata() {
    for sdk in [9, 14] {
        let expected = "A\0€😋";
        let bytes = make_clip(sdk, "METADATA MUST NOT BE COPIED", expected, "text/plain");
        let decoded = ParcelCodec::decode_service_output(&dump(&bytes)).unwrap();
        assert_eq!(decoded, bytes);
        let result = ParcelCodec::parse_clipboard_response(&decoded, sdk).unwrap();
        assert!(!result.empty);
        assert_eq!(result.text, expected);
        assert!(!result.text.contains("METADATA"));
    }
    let empty = ParcelCodec::parse_clipboard_response(&[0; 8], 14).unwrap();
    assert!(empty.empty);
    let mut denied = Vec::new();
    put32(&mut denied, 0xffff_fffe);
    put16(&mut denied, "Unknown package");
    let error = ParcelCodec::parse_clipboard_response(&denied, 14).unwrap_err();
    assert!(error.contains("Unknown package"));
    assert!(ParcelCodec::parse_clipboard_response(&[0, 0, 0], 14).is_err());
    let non_text = make_clip(14, "label", "not plain text", "image/png");
    assert!(ParcelCodec::parse_clipboard_response(&non_text, 14).is_err());
    assert!(ParcelCodec::decode_service_output("Result: Parcel(0000000g 00000000 '........')").is_err());
    let single = ParcelCodec::decode_service_output("Result: Parcel(00000000 00000000 '........')").unwrap();
    assert_eq!(single.len(), 8);
    assert!(ParcelCodec::parse_clipboard_response(&single, 14).unwrap().empty);
}
