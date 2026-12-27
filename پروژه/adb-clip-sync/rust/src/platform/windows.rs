use crate::image_codec::{decode_image, encode_png};
use crate::model::{Clip, ClipboardBackend, Image};
use std::ptr;
use std::sync::Arc;
use std::thread;
use std::time::Duration;
use windows_sys::Win32::Foundation::{GlobalFree, HANDLE, HGLOBAL, HWND};
use windows_sys::Win32::System::DataExchange::{
    CloseClipboard, EmptyClipboard, GetClipboardData, IsClipboardFormatAvailable, OpenClipboard,
    RegisterClipboardFormatW, SetClipboardData,
};
use windows_sys::Win32::System::Memory::{GlobalAlloc, GlobalLock, GlobalSize, GlobalUnlock, GHND};
use windows_sys::Win32::System::Ole::{CF_DIBV5, CF_UNICODETEXT};

const CF_UNICODETEXT_U32: u32 = CF_UNICODETEXT as u32;
const CF_DIBV5_U32: u32 = CF_DIBV5 as u32;
const DIBV5_HEADER_SIZE: usize = 124;
const BI_RGB: u32 = 0;
const BI_BITFIELDS: u32 = 3;
const LCS_SRGB: u32 = 0x7352_4742;

/// Win32 clipboard backend. All methods are called serially from the runtime
/// worker, which also avoids concurrent OpenClipboard calls from other threads.
pub struct WindowsClipboard;

impl ClipboardBackend for WindowsClipboard {
    fn read(&mut self) -> Result<Clip, String> {
        read_clipboard()
    }

    fn write(&mut self, clip: &Clip) -> Result<(), String> {
        write_clipboard(clip)
    }
}

struct ClipboardGuard;

impl ClipboardGuard {
    fn open() -> Result<Self, String> {
        for attempt in 0..5 {
            if unsafe { OpenClipboard(ptr::null_mut()) } != 0 {
                return Ok(Self);
            }
            if attempt < 4 {
                thread::sleep(Duration::from_millis(5));
            }
        }
        Err("The Windows clipboard is occupied by another application.".into())
    }
}

impl Drop for ClipboardGuard {
    fn drop(&mut self) {
        unsafe {
            CloseClipboard();
        }
    }
}

fn read_clipboard() -> Result<Clip, String> {
    let _guard = ClipboardGuard::open()?;
    let text = read_text()?;
    let image = read_image()?;
    Ok(Clip {
        text: text.filter(|value| !value.is_empty()).map(Arc::from),
        image,
    })
}

fn write_clipboard(clip: &Clip) -> Result<(), String> {
    if clip.is_empty() {
        return Err("Empty clips are not written to the Windows clipboard.".into());
    }
    // Prepare every buffer before EmptyClipboard so an encoding error cannot
    // destroy the user's current clipboard value.
    let text_bytes = if clip.has_text() {
        Some(utf16_clipboard_bytes(clip.text()))
    } else {
        None
    };
    let image_bytes = if let Some(image) = &clip.image {
        let png = encode_png(image)?;
        let dib = encode_dibv5(image)?;
        Some((png, dib))
    } else {
        None
    };

    let _guard = ClipboardGuard::open()?;
    if unsafe { EmptyClipboard() } == 0 {
        return Err(last_error("Could not empty the Windows clipboard"));
    }
    if let Some(bytes) = text_bytes {
        set_global(CF_UNICODETEXT_U32, &bytes)?;
    }
    if let Some((png, dib)) = image_bytes {
        let png_format = register_png_format()?;
        // Keep the same compatibility order as the Rust arboard backend:
        // PNG first, then a DIBV5 representation for older Windows programs.
        set_global(png_format, &png)?;
        set_global(CF_DIBV5_U32, &dib)?;
    }
    Ok(())
}

fn read_text() -> Result<Option<String>, String> {
    let Some(bytes) = read_global(CF_UNICODETEXT_U32)? else {
        return Ok(None);
    };
    if bytes.len() % 2 != 0 {
        return Err("Windows returned an odd-sized Unicode clipboard value.".into());
    }
    let mut units: Vec<u16> = bytes
        .chunks_exact(2)
        .map(|pair| u16::from_le_bytes([pair[0], pair[1]]))
        .collect();
    if let Some(end) = units.iter().position(|unit| *unit == 0) {
        units.truncate(end);
    }
    String::from_utf16(&units)
        .map(Some)
        .map_err(|_| "Windows clipboard text is not valid UTF-16.".into())
}

fn read_image() -> Result<Option<Image>, String> {
    let png_format = register_png_format()?;
    if unsafe { IsClipboardFormatAvailable(png_format) } != 0 {
        if let Some(bytes) = read_global(png_format)? {
            return decode_image(&bytes).map(Some);
        }
    }
    if unsafe { IsClipboardFormatAvailable(CF_DIBV5_U32) } != 0 {
        if let Some(bytes) = read_global(CF_DIBV5_U32)? {
            return decode_dibv5(&bytes).map(Some);
        }
    }
    Ok(None)
}

fn read_global(format: u32) -> Result<Option<Vec<u8>>, String> {
    if unsafe { IsClipboardFormatAvailable(format) } == 0 {
        return Ok(None);
    }
    let handle = unsafe { GetClipboardData(format) };
    if handle.is_null() {
        return Ok(None);
    }
    let size = unsafe { GlobalSize(handle) };
    if size == 0 {
        return Ok(Some(Vec::new()));
    }
    let pointer = unsafe { GlobalLock(handle) };
    if pointer.is_null() {
        return Err(last_error("Could not lock Windows clipboard memory"));
    }
    let bytes = unsafe { std::slice::from_raw_parts(pointer as *const u8, size) }.to_vec();
    unsafe {
        GlobalUnlock(handle);
    }
    Ok(Some(bytes))
}

fn set_global(format: u32, bytes: &[u8]) -> Result<(), String> {
    let handle = unsafe { GlobalAlloc(GHND, bytes.len().max(1)) };
    if handle.is_null() {
        return Err(last_error("Could not allocate Windows clipboard memory"));
    }
    let pointer = unsafe { GlobalLock(handle) };
    if pointer.is_null() {
        unsafe {
            GlobalFree(handle);
        }
        return Err(last_error("Could not lock Windows clipboard memory"));
    }
    unsafe {
        ptr::copy_nonoverlapping(bytes.as_ptr(), pointer as *mut u8, bytes.len());
        GlobalUnlock(handle);
    }
    let result = unsafe { SetClipboardData(format, handle as HANDLE) };
    if result.is_null() {
        unsafe {
            GlobalFree(handle);
        }
        return Err(last_error("Could not set Windows clipboard data"));
    }
    // On success the system owns the global handle; do not free it here.
    Ok(())
}

fn register_png_format() -> Result<u32, String> {
    let name: Vec<u16> = "PNG".encode_utf16().chain(Some(0)).collect();
    let format = unsafe { RegisterClipboardFormatW(name.as_ptr()) };
    if format == 0 {
        Err(last_error("Could not register the PNG clipboard format"))
    } else {
        Ok(format)
    }
}

fn last_error(context: &str) -> String {
    format!("{context}: {}", std::io::Error::last_os_error())
}

fn utf16_clipboard_bytes(text: &str) -> Vec<u8> {
    let mut units: Vec<u16> = text.encode_utf16().collect();
    units.push(0);
    units.iter().flat_map(|unit| unit.to_le_bytes()).collect()
}

fn encode_dibv5(image: &Image) -> Result<Vec<u8>, String> {
    if image.width > i32::MAX as u32 || image.height > i32::MAX as u32 {
        return Err("Image dimensions are too large for a Windows DIB.".into());
    }
    let width = image.width as usize;
    let height = image.height as usize;
    let row_stride = width
        .checked_mul(4)
        .ok_or_else(|| "DIB row size overflow.".to_string())?;
    let pixel_bytes = row_stride
        .checked_mul(height)
        .ok_or_else(|| "DIB size overflow.".to_string())?;
    if pixel_bytes > u32::MAX as usize {
        return Err("DIB is too large.".into());
    }
    let mut output = vec![0u8; DIBV5_HEADER_SIZE + pixel_bytes];
    put_u32(&mut output, 0, DIBV5_HEADER_SIZE as u32);
    put_i32(&mut output, 4, image.width as i32);
    put_i32(&mut output, 8, image.height as i32);
    put_u16(&mut output, 12, 1);
    put_u16(&mut output, 14, 32);
    put_u32(&mut output, 16, BI_BITFIELDS);
    put_u32(&mut output, 20, pixel_bytes as u32);
    put_u32(&mut output, 40, 0x00ff_0000);
    put_u32(&mut output, 44, 0x0000_ff00);
    put_u32(&mut output, 48, 0x0000_00ff);
    put_u32(&mut output, 52, 0xff00_0000);
    put_u32(&mut output, 56, LCS_SRGB);

    // Windows DIB rows are bottom-up and 32-bit pixels are BGRA here.
    for y in (0..height).rev() {
        for x in 0..width {
            let at = (y * width + x) * 4;
            let rgba = &image.rgba.as_ref()[at..at + 4];
            let destination = DIBV5_HEADER_SIZE + (height - 1 - y) * row_stride + x * 4;
            output[destination] = rgba[2];
            output[destination + 1] = rgba[1];
            output[destination + 2] = rgba[0];
            output[destination + 3] = rgba[3];
        }
    }
    Ok(output)
}

fn decode_dibv5(bytes: &[u8]) -> Result<Image, String> {
    if bytes.len() < DIBV5_HEADER_SIZE {
        return Err("Windows returned a truncated DIBV5 clipboard image.".into());
    }
    let width = get_i32(bytes, 4);
    let height = get_i32(bytes, 8);
    if width <= 0 || height == 0 || height == i32::MIN {
        return Err("Windows returned invalid DIB dimensions.".into());
    }
    let width = width as usize;
    let height_abs = height.unsigned_abs() as usize;
    let bit_count = get_u16(bytes, 14) as usize;
    let compression = get_u32(bytes, 16);
    if !matches!(bit_count, 24 | 32) {
        return Err("Only 24-bit and 32-bit Windows clipboard DIBs are supported.".into());
    }
    let bytes_per_pixel = bit_count / 8;
    let row_stride = width
        .checked_mul(bytes_per_pixel)
        .and_then(|value| value.checked_add(3))
        .map(|value| value & !3)
        .ok_or_else(|| "DIB row size overflow.".to_string())?;
    let required = row_stride
        .checked_mul(height_abs)
        .ok_or_else(|| "DIB size overflow.".to_string())?;
    if required > bytes.len() - DIBV5_HEADER_SIZE {
        return Err("Windows returned a truncated DIB pixel buffer.".into());
    }
    if width.checked_mul(height_abs).map_or(true, |pixels| pixels > crate::model::MAX_DECODED_PIXELS) {
        return Err("Decoded image exceeds the safety limit.".into());
    }
    let red_mask = get_u32(bytes, 40);
    let green_mask = get_u32(bytes, 44);
    let blue_mask = get_u32(bytes, 48);
    let alpha_mask = get_u32(bytes, 52);
    let mut rgba = vec![0u8; width * height_abs * 4];
    for y in 0..height_abs {
        let source_y = if height > 0 { height_abs - 1 - y } else { y };
        let row = DIBV5_HEADER_SIZE + source_y * row_stride;
        for x in 0..width {
            let source = row + x * bytes_per_pixel;
            let destination = (y * width + x) * 4;
            if bit_count == 24 {
                rgba[destination] = bytes[source + 2];
                rgba[destination + 1] = bytes[source + 1];
                rgba[destination + 2] = bytes[source];
                rgba[destination + 3] = 255;
            } else {
                let pixel = u32::from_le_bytes(bytes[source..source + 4].try_into().expect("four bytes"));
                rgba[destination] = masked_channel(pixel, red_mask, 0);
                rgba[destination + 1] = masked_channel(pixel, green_mask, 0);
                rgba[destination + 2] = masked_channel(pixel, blue_mask, 0);
                rgba[destination + 3] = if alpha_mask == 0 && compression == BI_RGB {
                    255
                } else {
                    masked_channel(pixel, alpha_mask, 255)
                };
            }
        }
    }
    let mut image = Image::new(width as u32, height_abs as u32, rgba, Vec::new())?;
    let png = encode_png(&image)?;
    image.encoded = Arc::from(png);
    Ok(image)
}

fn masked_channel(pixel: u32, mask: u32, default: u8) -> u8 {
    if mask == 0 {
        return default;
    }
    let shift = mask.trailing_zeros();
    let maximum = mask >> shift;
    let value = (pixel & mask) >> shift;
    ((value as u64 * 255 + maximum as u64 / 2) / maximum as u64) as u8
}

fn put_u16(bytes: &mut [u8], at: usize, value: u16) {
    bytes[at..at + 2].copy_from_slice(&value.to_le_bytes());
}

fn put_u32(bytes: &mut [u8], at: usize, value: u32) {
    bytes[at..at + 4].copy_from_slice(&value.to_le_bytes());
}

fn put_i32(bytes: &mut [u8], at: usize, value: i32) {
    bytes[at..at + 4].copy_from_slice(&value.to_le_bytes());
}

fn get_u16(bytes: &[u8], at: usize) -> u16 {
    u16::from_le_bytes([bytes[at], bytes[at + 1]])
}

fn get_u32(bytes: &[u8], at: usize) -> u32 {
    u32::from_le_bytes(bytes[at..at + 4].try_into().expect("four bytes"))
}

fn get_i32(bytes: &[u8], at: usize) -> i32 {
    i32::from_le_bytes(bytes[at..at + 4].try_into().expect("four bytes"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dib_round_trip_preserves_rgba() {
        let image = Image::new(2, 2, vec![
            255, 0, 0, 255, 0, 255, 0, 128,
            0, 0, 255, 255, 10, 20, 30, 40,
        ], Vec::new()).unwrap();
        let encoded = encode_dibv5(&image).unwrap();
        let decoded = decode_dibv5(&encoded).unwrap();
        assert_eq!(decoded.width, 2);
        assert_eq!(decoded.height, 2);
        assert_eq!(decoded.rgba.as_ref(), image.rgba.as_ref());
    }

    #[test]
    fn unicode_clipboard_bytes_include_terminator() {
        let bytes = utf16_clipboard_bytes("A😋");
        assert!(bytes.ends_with(&[0, 0]));
        assert!(bytes.len() >= 8);
    }
}
