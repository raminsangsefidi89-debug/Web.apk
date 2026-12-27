using System.Globalization;
using ADBClipboardSync.Models;

namespace ADBClipboardSync.Sync;

public enum HelperRecordType { Text, Image, Empty, Error, Ok, Version }

public sealed class HelperRecord
{
    public HelperRecordType Type { get; init; }
    public ulong Size { get; init; }
    public string Message { get; init; } = string.Empty;
}

public sealed class HelperProtocolResult
{
    public bool Valid { get; init; }
    public bool HasError { get; init; }
    public string Error { get; init; } = string.Empty;
    public IReadOnlyList<HelperRecord> Records { get; init; } = Array.Empty<HelperRecord>();
}

public static class HelperProtocol
{
    public const string Prefix = "ADB_CLIP_V2 ";

    public static int FindProtocolOffset(string output)
    {
        var offset = 0;
        while (offset <= output.Length)
        {
            if (output.AsSpan(offset).StartsWith(Prefix, StringComparison.Ordinal)) return offset;
            var newline = output.IndexOf('\n', offset);
            if (newline < 0) break;
            offset = newline + 1;
        }
        return -1;
    }

    public static string Payload(string output)
    {
        var offset = FindProtocolOffset(output);
        return offset < 0 ? output : output[offset..];
    }

    public static HelperProtocolResult Parse(string output)
    {
        var records = new List<HelperRecord>();
        var hasError = false;
        var error = string.Empty;
        var valid = true;
        var start = 0;
        while (start <= output.Length)
        {
            var end = output.IndexOf('\n', start);
            var line = end < 0 ? output[start..] : output[start..end];
            start = end < 0 ? output.Length + 1 : end + 1;
            line = line.TrimEnd('\r');
            if (line.Length == 0) continue;
            if (!line.StartsWith(Prefix, StringComparison.Ordinal)) return Invalid();
            var body = line[Prefix.Length..];
            var record = new HelperRecord();
            if (body == "EMPTY") record = new HelperRecord { Type = HelperRecordType.Empty };
            else if (body is "OK TEXT" or "OK IMAGE" or "OK BOTH")
                record = new HelperRecord { Type = HelperRecordType.Ok, Message = body };
            else if (body == "VERSION 2")
                record = new HelperRecord { Type = HelperRecordType.Version, Message = body };
            else if (body.StartsWith("ERROR ", StringComparison.Ordinal))
            {
                record = new HelperRecord { Type = HelperRecordType.Error, Message = body[6..] };
                hasError = true;
                error = record.Message;
            }
            else
            {
                var space = body.IndexOf(' ');
                if (space <= 0) return Invalid();
                var kind = body[..space];
                var type = kind switch
                {
                    "TEXT" => HelperRecordType.Text,
                    "IMAGE" => HelperRecordType.Image,
                    _ => (HelperRecordType?)null,
                };
                if (type is null || !TryParseSize(body[(space + 1)..], out var size)) return Invalid();
                record = new HelperRecord { Type = type.Value, Size = size };
            }
            records.Add(record);
        }
        return new HelperProtocolResult
        {
            Valid = valid && records.Count > 0 && !hasError,
            HasError = hasError,
            Error = error,
            Records = records,
        };

        HelperProtocolResult Invalid() => new() { Valid = false, HasError = hasError, Error = error, Records = records };
    }

    private static bool TryParseSize(string value, out ulong size)
    {
        size = 0;
        if (value.Length == 0) return false;
        foreach (var ch in value)
        {
            if (ch is < '0' or > '9') return false;
            var digit = (ulong)(ch - '0');
            if (size > (ulong.MaxValue - digit) / 10) return false;
            size = size * 10 + digit;
        }
        return size <= ClipboardClip.MaximumPayloadBytes;
    }

    public static bool IsReadResponse(HelperProtocolResult result)
    {
        if (!result.Valid || result.HasError || result.Records.Count == 0) return false;
        var valueRecords = 0;
        var sawEmpty = false;
        var sawText = false;
        var sawImage = false;
        foreach (var record in result.Records)
        {
            if (record.Type == HelperRecordType.Empty)
            {
                sawEmpty = true;
                continue;
            }
            if (record.Type is not (HelperRecordType.Text or HelperRecordType.Image)) return false;
            valueRecords++;
            if (record.Type == HelperRecordType.Text)
            {
                if (sawText) return false;
                sawText = true;
            }
            else
            {
                if (sawImage) return false;
                sawImage = true;
            }
        }
        if (sawEmpty) return result.Records.Count == 1 && valueRecords == 0;
        return valueRecords == result.Records.Count && valueRecords is >= 1 and <= 2 && (sawText || sawImage);
    }

    public static bool IsWriteResponse(HelperProtocolResult result, string expected)
        => result.Valid && !result.HasError && result.Records.Count == 1
            && result.Records[0].Type == HelperRecordType.Ok
            && result.Records[0].Message == expected;
}
