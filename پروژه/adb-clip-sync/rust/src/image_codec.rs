use crate::model::{Image, MAX_DECODED_PIXELS};
use image::ImageFormat;
use std::io::Cursor;

/// Decode a PNG/JPEG/BMP payload supplied by the Android helper.
pub fn decode_image(bytes: &[u8]) -> Result<Image, String> {
    if bytes.is_empty() {
        return Err("The Android clipboard image is empty.".into());
    }
    let decoded = image::load_from_memory(bytes)
        .map_err(|error| format!("Android returned an unsupported or corrupt image: {error}"))?;
    let rgba = decoded.to_rgba8();
    let (width, height) = rgba.dimensions();
    let pixels = width as usize * height as usize;
    if pixels > MAX_DECODED_PIXELS {
        return Err("Decoded image exceeds the safety limit.".into());
    }
    Image::new(width, height, rgba.into_raw(), bytes.to_vec())
}

/// Encode normalized RGBA pixels for Android or for the Windows PNG clipboard
/// format. The original encoded bytes are retained when they are available.
pub fn encode_png(image: &Image) -> Result<Vec<u8>, String> {
    let rgba = image::RgbaImage::from_raw(
        image.width,
        image.height,
        image.rgba.as_ref().to_vec(),
    )
    .ok_or_else(|| "Could not construct the RGBA image buffer.".to_string())?;
    let mut output = Cursor::new(Vec::new());
    image::DynamicImage::ImageRgba8(rgba)
        .write_to(&mut output, ImageFormat::Png)
        .map_err(|error| format!("Could not encode clipboard PNG: {error}"))?;
    let bytes = output.into_inner();
    if bytes.len() > crate::model::MAX_PAYLOAD_BYTES {
        return Err("Encoded clipboard PNG exceeds the 16 MiB payload limit.".into());
    }
    Ok(bytes)
}

pub fn image_for_android(image: &Image) -> Result<Vec<u8>, String> {
    if image.encoded.is_empty() {
        encode_png(image)
    } else if image.encoded.len() > crate::model::MAX_PAYLOAD_BYTES {
        Err("The clipboard image exceeds the 16 MiB payload limit.".into())
    } else {
        Ok(image.encoded.as_ref().to_vec())
    }
}
