using System.Windows;
using ADBClipboardSync.Models;

namespace ADBClipboardSync.Services;

public sealed class WindowsClipboardReadResult
{
    public bool Success { get; init; }
    public string Error { get; init; } = string.Empty;
    public ClipboardClip Clip { get; init; } = ClipboardClip.Empty();
}

/// <summary>Clipboard calls must stay on an STA thread. The WPF view model calls
/// this service on the UI dispatcher, while ADB work runs asynchronously.</summary>
public sealed class WindowsClipboardService
{
    public WindowsClipboardReadResult Read()
    {
        try
        {
            var clip = new ClipboardClip();
            if (Clipboard.ContainsText())
            {
                clip.HasText = true;
                clip.TextUtf8 = Clipboard.GetText();
            }
            if (Clipboard.ContainsImage())
            {
                var image = Clipboard.GetImage();
                if (image is not null)
                {
                    var png = ImageCodec.EncodePng(image);
                    if (png.Length > ClipboardClip.MaximumPayloadBytes)
                        throw new InvalidDataException("The clipboard image is too large (maximum 16 MB).");
                    clip.HasImage = true;
                    clip.ImageEncoding = ImageEncoding.Encoded;
                    clip.ImageBytes = png;
                }
            }
            return new WindowsClipboardReadResult { Success = true, Clip = clip };
        }
        catch (Exception ex)
        {
            return new WindowsClipboardReadResult { Success = false, Error = $"Windows could not read the clipboard: {ex.Message}" };
        }
    }

    public bool TryWrite(ClipboardClip clip, out string error)
    {
        error = string.Empty;
        if (!clip.HasContent)
        {
            error = "Empty clips are not written to the clipboard.";
            return false;
        }
        try
        {
            var data = new DataObject();
            if (clip.HasText && !string.IsNullOrEmpty(clip.TextUtf8)) data.SetData(DataFormats.UnicodeText, clip.TextUtf8);
            if (clip.HasImage)
            {
                var image = ImageCodec.Decode(clip.ImageBytes, clip.ImageEncoding);
                data.SetData(DataFormats.Bitmap, image);
                data.SetData(DataFormats.Dib, ImageCodec.BitmapSourceToDib(image));
            }
            Clipboard.SetDataObject(data, true);
            return true;
        }
        catch (Exception ex)
        {
            error = $"Windows rejected the clipboard: {ex.Message}";
            return false;
        }
    }
}
