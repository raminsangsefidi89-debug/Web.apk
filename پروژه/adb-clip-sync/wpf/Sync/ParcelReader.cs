using System.Text;

namespace ADBClipboardSync.Sync;

public sealed class ParcelReadResult
{
    public bool Success { get; set; }
    public bool Empty { get; set; }
    public string Text { get; set; } = string.Empty;
    public string Error { get; set; } = string.Empty;
}

/// <summary>A bounds-checked reader for the small Android Parcel subset used by
/// IClipboard.getPrimaryClip. Unknown/styled values are rejected, never guessed.</summary>
public sealed class ParcelReader
{
    private readonly byte[] _bytes;
    private int _position;
    public string Error { get; private set; } = string.Empty;
    public int Remaining => _bytes.Length - _position;

    public ParcelReader(byte[] bytes) => _bytes = bytes;

    public bool ReadI32(out int value)
    {
        value = 0;
        if (!ReadU32(out var word)) return false;
        value = unchecked((int)word);
        return true;
    }

    public bool ReadU32(out uint value)
    {
        value = 0;
        if (Remaining < 4) return Fail("Unexpected end of Parcel.");
        value = (uint)(_bytes[_position]
            | (_bytes[_position + 1] << 8)
            | (_bytes[_position + 2] << 16)
            | (_bytes[_position + 3] << 24));
        _position += 4;
        return true;
    }

    public bool Skip(int count)
    {
        if (count < 0 || count > Remaining) return Fail("Unexpected end of Parcel.");
        _position += count;
        return true;
    }

    public bool ReadString16(out string value, out bool isNull)
    {
        value = string.Empty;
        isNull = false;
        if (!ReadI32(out var length)) return false;
        if (length == -1)
        {
            isNull = true;
            return true;
        }
        if (length < 0 || (long)length * 2 > Remaining) return Fail("Invalid UTF-16 string length in Parcel.");
        var dataBytes = length * 2;
        var padded = Align4(dataBytes + 2);
        if (padded > Remaining) return Fail("Truncated UTF-16 string in Parcel.");
        var chars = new char[length];
        for (var i = 0; i < length; i++)
        {
            var at = _position + i * 2;
            chars[i] = (char)(_bytes[at] | (_bytes[at + 1] << 8));
        }
        value = new string(chars);
        _position += dataBytes;
        return Skip(padded - dataBytes);
    }

    public bool ReadString8(out string value, out bool isNull)
    {
        value = string.Empty;
        isNull = false;
        if (!ReadI32(out var length)) return false;
        if (length == -1)
        {
            isNull = true;
            return true;
        }
        if (length < 0 || length > Remaining) return Fail("Invalid UTF-8 string length in Parcel.");
        var dataBytes = length;
        var padded = Align4(dataBytes + 1);
        if (padded > Remaining) return Fail("Truncated UTF-8 string in Parcel.");
        if (!TryDecodeModifiedUtf8(_bytes, _position, dataBytes, out value)) return Fail("Invalid modified UTF-8 string in Parcel.");
        _position += dataBytes;
        return Skip(padded - dataBytes);
    }

    public bool SkipStringList(out bool hasPlainText)
    {
        hasPlainText = false;
        if (!ReadI32(out var count)) return false;
        if (count == -1) return true;
        if (count < 0 || count > 4096) return Fail("Invalid string list in Parcel.");
        for (var i = 0; i < count; i++)
        {
            if (!ReadString16(out var value, out _)) return false;
            if (value == "text/plain") hasPlainText = true;
        }
        return true;
    }

    public bool SkipBundle()
    {
        if (!ReadI32(out var length)) return false;
        if (length == -1 || length == 0) return true;
        if (length < 0 || length > Remaining) return Fail("Invalid bundle length in Parcel.");
        if (length % 4 != 0) return Fail("Invalid bundle length in Parcel.");
        if (!ReadU32(out var magic)) return false;
        if (magic is not (0x4c444e42 or 0x4c444e44)) return Fail("Invalid bundle magic in Parcel.");
        return Skip(length);
    }

    public bool ReadCharSequence(out string value, bool utf8String)
    {
        value = string.Empty;
        if (!ReadI32(out var kind)) return false;
        if (kind is not (0 or 1)) return Fail("Unknown CharSequence kind in Parcel.");
        bool isNull;
        var ok = utf8String ? ReadString8(out value, out isNull) : ReadString16(out value, out isNull);
        if (!ok) return false;
        if (kind == 0) return Fail("Styled clipboard text requires the device helper.");
        if (isNull) value = string.Empty;
        return true;
    }

    private static int Align4(int value) => (value + 3) & ~3;

    private bool Fail(string message)
    {
        if (Error.Length == 0) Error = message;
        return false;
    }

    private static bool TryDecodeModifiedUtf8(byte[] data, int offset, int size, out string value)
    {
        var chars = new List<char>(size);
        var at = offset;
        var end = offset + size;
        value = string.Empty;
        while (at < end)
        {
            var first = data[at++];
            uint unit;
            if ((first & 0x80) == 0) unit = first;
            else if ((first & 0xe0) == 0xc0)
            {
                if (at >= end || (data[at] & 0xc0) != 0x80) return false;
                unit = (uint)((first & 0x1f) << 6) | (uint)(data[at++] & 0x3f);
                if (unit < 0x80 && unit != 0) return false;
            }
            else if ((first & 0xf0) == 0xe0)
            {
                if (at + 1 >= end || (data[at] & 0xc0) != 0x80 || (data[at + 1] & 0xc0) != 0x80) return false;
                unit = (uint)((first & 0x0f) << 12) | (uint)((data[at] & 0x3f) << 6) | (uint)(data[at + 1] & 0x3f);
                at += 2;
                if (unit < 0x800) return false;
            }
            else return false; // Java modified UTF-8 uses surrogate pairs, not 4-byte UTF-8.
            chars.Add((char)unit);
        }
        value = new string(chars.ToArray());
        return true;
    }
}

public static class ParcelCodec
{
    public static bool DecodeServiceOutput(string output, out byte[] bytes, out string error)
    {
        var result = new List<byte>();
        error = string.Empty;
        foreach (var line in output.Replace("\r", string.Empty).Split('\n'))
        {
            var at = -1;
            var colon = line.IndexOf(':');
            var offset = line.IndexOf("0x", StringComparison.Ordinal);
            if (colon >= 0 && offset >= 0 && offset < colon) at = colon + 1;
            else
            {
                var parcel = line.IndexOf("Parcel(", StringComparison.Ordinal);
                if (parcel >= 0) at = parcel + 7;
            }
            if (at < 0) continue;
            for (var wordIndex = 0; wordIndex < 4; wordIndex++)
            {
                if (!TryReadHexWord(line, ref at, out var word)) break;
                result.Add((byte)(word & 0xff));
                result.Add((byte)((word >> 8) & 0xff));
                result.Add((byte)((word >> 16) & 0xff));
                result.Add((byte)((word >> 24) & 0xff));
                if (result.Count > 4 * 1024 * 1024)
                {
                    bytes = Array.Empty<byte>();
                    error = "ADB clipboard response is too large.";
                    return false;
                }
            }
        }
        if (result.Count == 0)
        {
            bytes = Array.Empty<byte>();
            error = "ADB returned no readable Parcel data.";
            return false;
        }
        bytes = result.ToArray();
        return true;
    }

    private static bool TryReadHexWord(string line, ref int at, out uint value)
    {
        value = 0;
        while (at < line.Length && line[at] is ' ' or '\t') at++;
        if (at + 8 > line.Length) return false;
        if (at + 8 < line.Length)
        {
            var delimiter = line[at + 8];
            if (delimiter is not (' ' or '\t' or '\r' or '\'' or ')')) return false;
        }
        uint result = 0;
        for (var i = 0; i < 8; i++)
        {
            var digit = HexDigit(line[at + i]);
            if (digit < 0) return false;
            result = (result << 4) | (uint)digit;
        }
        at += 8;
        value = result;
        return true;
    }

    private static int HexDigit(char ch) => ch switch
    {
        >= '0' and <= '9' => ch - '0',
        >= 'a' and <= 'f' => ch - 'a' + 10,
        >= 'A' and <= 'F' => ch - 'A' + 10,
        _ => -1,
    };

    public static ParcelReadResult ParseClipboardResponse(byte[] bytes, int sdk)
    {
        var result = new ParcelReadResult();
        var reader = new ParcelReader(bytes);
        if (!reader.ReadI32(out var exception))
        {
            result.Error = reader.Error;
            return result;
        }
        if (exception != 0)
        {
            reader.ReadString16(out var message, out _);
            result.Error = "Android clipboard service rejected the read" + (message.Length > 0 ? ": " + message : string.Empty);
            return result;
        }
        if (!reader.ReadI32(out var hasClip))
        {
            result.Error = reader.Error;
            return result;
        }
        if (hasClip == 0)
        {
            result.Success = true;
            result.Empty = true;
            return result;
        }
        if (hasClip != 1)
        {
            result.Error = "Invalid ClipData presence marker in ADB response.";
            return result;
        }
        return ParseClipData(reader, sdk);
    }

    private static ParcelReadResult ParseClipData(ParcelReader reader, int sdk)
    {
        var result = new ParcelReadResult();
        if (!reader.ReadCharSequence(out _, sdk >= 11) || !reader.SkipStringList(out var hasPlainText))
        {
            result.Error = reader.Error;
            return result;
        }
        if (!hasPlainText)
        {
            result.Error = "Clipboard does not contain plain text; use the device helper for this clip.";
            return result;
        }
        if (!reader.SkipBundle()) { result.Error = reader.Error; return result; }
        if (sdk >= 9 && !reader.Skip(8)) { result.Error = reader.Error; return result; }
        if (sdk >= 12 && (!reader.Skip(4) || !reader.Skip(4) || !reader.SkipBundle()))
        {
            result.Error = reader.Error;
            return result;
        }
        if (!reader.ReadU32(out var hasIcon)) { result.Error = reader.Error; return result; }
        if (hasIcon != 0)
        {
            result.Error = "Clipboard contains an icon; use the device helper for this clip.";
            return result;
        }
        if (!reader.ReadU32(out var itemCount)) { result.Error = reader.Error; return result; }
        if (itemCount > 4096) { result.Error = "Invalid ClipData item count."; return result; }
        if (itemCount == 0) { result.Success = true; result.Empty = true; return result; }
        if (!reader.ReadCharSequence(out var text, sdk >= 11))
        {
            result.Error = reader.Error;
            return result;
        }
        result.Success = true;
        result.Empty = text.Length == 0;
        result.Text = text;
        return result;
    }
}
