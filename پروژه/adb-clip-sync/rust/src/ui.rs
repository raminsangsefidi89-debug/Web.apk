use crate::adb::AdbService;
use crate::model::Image as ClipImage;
use crate::platform::WindowsClipboard;
use crate::runtime::{Command, Runtime, UiEvent};
use crate::settings::Settings;
use slint::{ComponentHandle, StandardListViewItem};
use std::cell::RefCell;
use std::sync::mpsc::{self, Sender};
use std::sync::{Arc, Mutex};
use tray_icon::menu::{Menu, MenuEvent, MenuItem, PredefinedMenuItem};
use tray_icon::{Icon, TrayIcon, TrayIconBuilder, TrayIconEvent};

slint::include_modules!();

thread_local! {
    static TRAY_ICON: RefCell<Option<TrayIcon>> = RefCell::new(None);
}

pub fn run() -> Result<(), String> {
    let settings = Settings::load();
    let adb = AdbService::new(&settings.adb_path);
    let (sender, receiver) = mpsc::channel();
    let window = MainWindow::new().map_err(|error| format!("Could not create Slint window: {error}"))?;
    let window_weak = window.as_weak();

    let event_weak = window_weak.clone();
    let event_callback = move |event: UiEvent| {
        let weak = event_weak.clone();
        let _ = weak.upgrade_in_event_loop(move |window| apply_event(&window, event));
    };
    let _runtime = Runtime::spawn(
        settings.clone(),
        Box::new(WindowsClipboard),
        adb,
        receiver,
        event_callback,
    )
    .map_err(|error| format!("Could not start the Rust worker: {error}"))?;

    {
        let sender = sender.clone();
        window.on_refresh_devices(move || {
            let _ = sender.send(Command::RefreshDevices);
        });
    }
    {
        let sender = sender.clone();
        window.on_sync_now(move |serial| {
            let _ = sender.send(Command::SyncNow(serial.to_string()));
        });
    }
    {
        let sender = sender.clone();
        window.on_copy_to_windows(move |serial| {
            let _ = sender.send(Command::CopyToWindows(serial.to_string()));
        });
    }
    {
        let sender = sender.clone();
        let weak = window.as_weak();
        window.on_save_settings(move || {
            let Some(window) = weak.upgrade() else { return };
            let interval = match window.get_interval_text().to_string().parse::<u32>() {
                Ok(value) => value.clamp(500, 30_000),
                Err(_) => {
                    window.set_status_text("Polling interval must be a number from 500 to 30000.".into());
                    return;
                }
            };
            let settings = Settings {
                adb_path: window.get_adb_path().to_string(),
                interval_ms: interval,
                auto_start: Settings::load().auto_start,
                install_helper: window.get_install_helper(),
                sync_images: window.get_sync_images(),
            };
            let _ = sender.send(Command::SaveSettings(settings));
        });
    }
    {
        let sender = sender.clone();
        window.on_select_device(move |serial| {
            let _ = sender.send(Command::SelectDevice(serial.to_string()));
        });
    }
    {
        let sender = sender.clone();
        window.on_device_chosen(move |serial| {
            let _ = sender.send(Command::SelectDevice(serial.to_string()));
        });
    }
    {
        let sender = sender.clone();
        window.on_search_history(move |query| {
            let _ = sender.send(Command::SearchHistory(query.to_string()));
        });
    }
    {
        let sender = sender.clone();
        window.on_clear_history(move || {
            let _ = sender.send(Command::ClearHistory);
        });
    }
    {
        let sender = sender.clone();
        window.on_copy_history_to_windows(move |id| {
            let _ = sender.send(Command::CopyHistoryToWindows(id.to_string()));
        });
    }
    {
        let sender = sender.clone();
        window.on_send_history_to_android(move |id| {
            let _ = sender.send(Command::SendHistoryToAndroid(id.to_string()));
        });
    }
    {
        let sender = sender.clone();
        let weak = window.as_weak();
        window.on_toggle_monitoring(move || {
            if let Some(window) = weak.upgrade() {
                let _ = sender.send(Command::SetMonitoring(window.get_monitoring()));
            }
        });
    }
    {
        let sender = sender.clone();
        window.on_quit_app(move || {
            let _ = sender.send(Command::Exit);
            let _ = slint::quit_event_loop();
        });
    }

    window
        .window()
        .on_close_requested(|| slint::CloseRequestResponse::HideWindow);
    if let Err(error) = setup_tray(sender.clone(), window_weak.clone()) {
        window.set_status_text(format!("Tray unavailable; the main window still works: {error}").into());
    }
    window.show().map_err(|error| format!("Could not show Slint window: {error}"))?;
    slint::run_event_loop_until_quit()
        .map_err(|error| format!("Slint event loop failed: {error}"))?;
    let _ = sender.send(Command::Exit);
    Ok(())
}

fn apply_event(window: &MainWindow, event: UiEvent) {
    match event {
        UiEvent::Status(status) => window.set_status_text(status.into()),
        UiEvent::Log(message) => window.set_log_text(message.into()),
        UiEvent::Devices(devices) => {
            let online = devices.iter().filter(|device| device.is_online()).count();
            window.set_device_summary(
                format!(
                    "{} online · {} total · select a device to sync",
                    online,
                    devices.len()
                )
                .into(),
            );
            let serials: Vec<slint::SharedString> = devices
                .iter()
                .map(|device| slint::SharedString::from(device.serial.clone()))
                .collect();
            let items: Vec<StandardListViewItem> = devices
                .into_iter()
                .map(|device| {
                    let model = device.display_name().replace('_', " ");
                    StandardListViewItem::from(slint::SharedString::from(format!(
                        "{}  ·  {}  ·  {}",
                        device.serial, model, device.state
                    )))
                })
                .collect();
            window.set_device_serials(slint::ModelRc::from(serials.as_slice()));
            window.set_device_list(slint::ModelRc::from(items.as_slice()));
        }
        UiEvent::WindowsClip(clip) => {
            window.set_windows_preview(clip.preview().into());
            set_preview_image(&window, clip.image.as_ref(), true);
        }
        UiEvent::AndroidClip(clip) => {
            window.set_android_preview(clip.preview().into());
            set_preview_image(&window, clip.image.as_ref(), false);
        }
        UiEvent::History(history) => {
            let ids: Vec<String> = history.iter().map(|item| item.id.clone()).collect();
            let previous = window.get_selected_history().to_string();
            let selected = if ids.contains(&previous) {
                previous
            } else {
                ids.first().cloned().unwrap_or_default()
            };
            let shared_ids: Vec<slint::SharedString> = ids
                .iter()
                .map(|id| slint::SharedString::from(id.as_str()))
                .collect();
            let items: Vec<StandardListViewItem> = history
                .into_iter()
                .map(|item| {
                    StandardListViewItem::from(slint::SharedString::from(format!(
                        "{}  ·  {}",
                        item.label, item.source
                    )))
                })
                .collect();
            window.set_history_ids(slint::ModelRc::from(shared_ids.as_slice()));
            window.set_history_list(slint::ModelRc::from(items.as_slice()));
            window.set_selected_history(selected.into());
        }
        UiEvent::Settings(settings) => {
            window.set_adb_path(settings.adb_path.into());
            window.set_interval_text(settings.interval_ms.to_string().into());
            window.set_install_helper(settings.install_helper);
            window.set_sync_images(settings.sync_images);
        }
        UiEvent::Monitoring(enabled) => window.set_monitoring(enabled),
        UiEvent::SelectedDevice(serial) => window.set_selected_serial(serial.into()),
        UiEvent::Quit => {
            let _ = slint::quit_event_loop();
        }
    }
}

fn set_preview_image(window: &MainWindow, image: Option<&ClipImage>, windows: bool) {
    let value = if let Some(image) = image {
        let buffer = slint::SharedPixelBuffer::<slint::Rgba8Pixel>::clone_from_slice(
            image.rgba.as_ref(),
            image.width,
            image.height,
        );
        slint::Image::from_rgba8(buffer)
    } else {
        slint::Image::default()
    };
    if windows {
        window.set_windows_image(value);
    } else {
        window.set_android_image(value);
    }
}

fn setup_tray(sender: Sender<Command>, weak: slint::Weak<MainWindow>) -> Result<(), String> {
    let menu = Menu::new();
    for (id, label) in [("open", "Open"), ("refresh", "Refresh devices"), ("exit", "Exit")] {
        let item = MenuItem::with_id(id, label, true, None);
        menu.append(&item).map_err(|error| format!("Could not create tray menu: {error}"))?;
    }
    menu.append(&PredefinedMenuItem::separator())
        .map_err(|error| format!("Could not create tray separator: {error}"))?;
    let icon = Icon::from_rgba(tray_icon_pixels(), 32, 32)
        .map_err(|error| format!("Could not create tray icon: {error}"))?;
    let tray = TrayIconBuilder::new()
        .with_menu(Box::new(menu))
        .with_icon(icon)
        .with_tooltip("ADB Clipboard Sync 3.1.0")
        .with_menu_on_left_click(false)
        .build()
        .map_err(|error| format!("Could not create system tray icon: {error}"))?;

    let weak = Arc::new(Mutex::new(weak));
    let menu_weak = weak.clone();
    let menu_sender = sender.clone();
    MenuEvent::set_event_handler(Some(move |event: tray_icon::menu::MenuEvent| {
        match event.id().as_ref() {
            "open" => show_window(&menu_weak),
            "refresh" => {
                let _ = menu_sender.send(Command::RefreshDevices);
            }
            "exit" => {
                let _ = menu_sender.send(Command::Exit);
            }
            _ => {}
        }
    }));
    let tray_weak = weak.clone();
    TrayIconEvent::set_event_handler(Some(move |event: TrayIconEvent| {
        if matches!(event, TrayIconEvent::Click { .. } | TrayIconEvent::DoubleClick { .. }) {
            show_window(&tray_weak);
        }
    }));
    TRAY_ICON.with(|slot| *slot.borrow_mut() = Some(tray));
    Ok(())
}

fn show_window(weak: &Arc<Mutex<slint::Weak<MainWindow>>>) {
    let weak = match weak.lock() {
        Ok(guard) => guard.clone(),
        Err(_) => return,
    };
    let _ = slint::invoke_from_event_loop(move || {
        if let Some(window) = weak.upgrade() {
            let _ = window.show();
        }
    });
}

fn tray_icon_pixels() -> Vec<u8> {
    let mut pixels = vec![0u8; 32 * 32 * 4];
    for y in 0..32 {
        for x in 0..32 {
            let at = (y * 32 + x) * 4;
            let border = x < 2 || y < 2 || x >= 30 || y >= 30;
            let clip = (8..24).contains(&x) && (5..28).contains(&y);
            let paper = (11..21).contains(&x) && (10..25).contains(&y);
            let color = if border {
                [59, 130, 246, 255]
            } else if clip && !paper {
                [219, 234, 254, 255]
            } else if paper {
                [239, 246, 255, 255]
            } else {
                [17, 24, 39, 255]
            };
            pixels[at..at + 4].copy_from_slice(&color);
        }
    }
    pixels
}

