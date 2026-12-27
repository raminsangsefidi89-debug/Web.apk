namespace ADBClipboardSync.Models;

public enum ImageEncoding
{
    None = 0,
    Encoded = 1,
    Dib = 2,
}

/// <summary>
/// A clipboard value keeps text and image bytes together.  In particular, a
/// text-only operation must never accidentally discard an image in the same clip.
/// </summary>
public sealed class ClipboardClip
{
    public const int MaximumPayloadBytes = 16 * 1024 * 1024;

    public bool HasText { get; set; }
    public string TextUtf8 { get; set; } = string.Empty;
    public bool HasImage { get; set; }
    public ImageEncoding ImageEncoding { get; set; } = ImageEncoding.None;
    public byte[] ImageBytes { get; set; } = Array.Empty<byte>();

    public bool HasContent => HasImage || (HasText && !string.IsNullOrEmpty(TextUtf8));
    public bool IsEmpty => !HasContent;

    public ClipboardClip Clone() => new()
    {
        HasText = HasText,
        TextUtf8 = TextUtf8,
        HasImage = HasImage,
        ImageEncoding = ImageEncoding,
        ImageBytes = ImageBytes.ToArray(),
    };

    public static ClipboardClip Empty() => new();

    public static ClipboardClip FromText(string? text)
    {
        var value = text ?? string.Empty;
        return new ClipboardClip
        {
            HasText = value.Length > 0,
            TextUtf8 = value,
        };
    }

    public bool SameAs(ClipboardClip? other)
    {
        if (other is null) return false;
        if (IsEmpty || other.IsEmpty) return IsEmpty == other.IsEmpty;
        return HasText == other.HasText
            && string.Equals(TextUtf8, other.TextUtf8, StringComparison.Ordinal)
            && HasImage == other.HasImage
            && ImageEncoding == other.ImageEncoding
            && ImageBytes.AsSpan().SequenceEqual(other.ImageBytes);
    }

    public string Preview()
    {
        if (HasImage && HasText && !string.IsNullOrEmpty(TextUtf8))
            return $"Text + image ({ImageBytes.Length} bytes)";
        if (HasImage) return $"Image ({ImageBytes.Length} bytes)";
        if (!string.IsNullOrEmpty(TextUtf8))
        {
            var text = TextUtf8.Replace('\r', ' ').Replace('\n', ' ');
            return text.Length <= 100 ? text : text[..100] + "...";
        }
        return "Empty clipboard";
    }
}
