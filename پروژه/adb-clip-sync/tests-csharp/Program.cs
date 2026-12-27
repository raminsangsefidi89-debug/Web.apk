using System.Text;
using ADBClipboardSync.Models;
using ADBClipboardSync.Sync;

namespace ADBClipboardSync.CoreTests;

internal static class Program
{
    private static void Main()
    {
        CheckClipboardAndSync();
        CheckHelperProtocol();
        CheckAdbHelpers();
        CheckParcel();
        Console.WriteLine("ADB Clipboard Sync C# core tests passed.");
    }

    private static void Check(bool condition, string message)
    {
        if (!condition) throw new InvalidOperationException(message);
    }

    private static void CheckClipboardAndSync()
    {
        var empty = ClipboardClip.Empty();
        var text = ClipboardClip.FromText("line one\nline two: مرحبا");
        Check(empty.IsEmpty && text.HasContent, "clip content flags");
        Check(text.SameAs(text.Clone()), "clip clone equality");
        var changed = text.Clone();
        changed.TextUtf8 += "changed";
        Check(!text.SameAs(changed), "text change detection");
        var image = new ClipboardClip { HasImage = true, ImageEncoding = ImageEncoding.Encoded, ImageBytes = new byte[] { 0, 1, 2, 255, 0, 10 } };
        var both = text.Clone();
        both.HasImage = true;
        both.ImageEncoding = image.ImageEncoding;
        both.ImageBytes = image.ImageBytes.ToArray();
        Check(both.HasContent && both.SameAs(both.Clone()), "combined text/image clip");
        var differentImage = both.Clone();
        differentImage.ImageBytes[2] = 9;
        Check(!both.SameAs(differentImage), "image byte change detection");

        var baseline = new SyncBaseline();
        var changes = SyncPlanner.GetChanges(baseline, text, image);
        Check(changes.FirstSight && !changes.Windows && !changes.Android, "first sight");
        Check(SyncPlanner.ChooseAction(changes, baseline, text, image) == SyncAction.PullAndroid, "first Android clip pulls");
        baseline.HasAndroid = true;
        baseline.Android = image.Clone();
        baseline.HasWindows = true;
        baseline.Windows = text.Clone();
        changes = SyncPlanner.GetChanges(baseline, text, image);
        Check(!changes.FirstSight && !changes.Windows && !changes.Android, "stable baseline");
        var newWindows = text.Clone();
        newWindows.TextUtf8 += " Windows";
        changes = SyncPlanner.GetChanges(baseline, newWindows, image);
        Check(changes.Windows && !changes.Android, "Windows change");
        Check(SyncPlanner.ChooseAction(changes, baseline, newWindows, image) == SyncAction.PushWindows, "Windows push");
        var newAndroid = image.Clone();
        newAndroid.ImageBytes[0] = 9;
        changes = SyncPlanner.GetChanges(baseline, newWindows, newAndroid);
        Check(changes.Windows && changes.Android, "simultaneous changes");
        Check(SyncPlanner.ChooseAction(changes, baseline, newWindows, newAndroid) == SyncAction.PushWindows, "Windows conflict priority");
        Check(SyncPlanner.ChooseAction(changes, baseline, newWindows, newAndroid, androidRequested: true) == SyncAction.PullAndroid, "manual Android request");
        baseline.RetryWindows = true;
        changes = SyncPlanner.GetChanges(baseline, text, image);
        Check(SyncPlanner.ChooseAction(changes, baseline, text, image) == SyncAction.PushWindows, "retry Windows");
        baseline.RetryWindows = false;
        baseline.RetryAndroid = true;
        Check(SyncPlanner.ChooseAction(changes, baseline, text, image) == SyncAction.PullAndroid, "retry Android");
        baseline.RetryAndroid = false;
        baseline.SuppressNextAndroidChange = true;
        changes = SyncPlanner.GetChanges(baseline, text, newAndroid);
        Check(!changes.Android, "read-back suppression");
        baseline.SuppressNextAndroidChange = false;
        baseline.HasWindows = true;
        baseline.Windows = text.Clone();
        baseline.HasAndroid = true;
        baseline.Android = image.Clone();
        changes = SyncPlanner.GetChanges(baseline, ClipboardClip.Empty(), image);
        Check(changes.Windows && SyncPlanner.ChooseAction(changes, baseline, ClipboardClip.Empty(), image) == SyncAction.None, "empty clips never auto-clear");
        Check(SyncPlanner.ShouldPreserveBaselineForManualRequest(true, false, false, true), "manual unavailable target preserves baseline");
        Check(!SyncPlanner.ShouldPreserveBaselineForManualRequest(true, true, true, true), "manual target acknowledges baseline");
    }

    private static void CheckHelperProtocol()
    {
        var parsed = HelperProtocol.Parse("ADB_CLIP_V2 TEXT 12\r\nADB_CLIP_V2 IMAGE 6\r\n");
        Check(parsed.Valid && HelperProtocol.IsReadResponse(parsed) && parsed.Records.Count == 2, "v2 read response");
        Check(!HelperProtocol.IsReadResponse(HelperProtocol.Parse("ADB_CLIP_V2 TEXT 1\nADB_CLIP_V2 TEXT 2\n")), "duplicate text rejected");
        Check(!HelperProtocol.IsReadResponse(HelperProtocol.Parse("ADB_CLIP_V2 EMPTY\nADB_CLIP_V2 TEXT 1\n")), "empty plus value rejected");
        Check(HelperProtocol.IsWriteResponse(HelperProtocol.Parse("ADB_CLIP_V2 OK BOTH\n"), "OK BOTH"), "write both response");
        Check(!HelperProtocol.IsWriteResponse(HelperProtocol.Parse("ADB_CLIP_V2 OK TEXT\n"), "OK BOTH"), "unexpected write response");
        Check(HelperProtocol.Parse("ADB_CLIP_V2 EMPTY\n").Valid, "empty response");
        Check(HelperProtocol.Parse("ADB_CLIP_V2 VERSION 2\n").Valid, "version response");
        var error = HelperProtocol.Parse("ADB_CLIP_V2 ERROR denied\n");
        Check(!error.Valid && error.HasError && error.Error == "denied", "protocol error");
        Check(!HelperProtocol.Parse("ordinary clipboard text\n").Valid, "arbitrary text is not a command");
        Check(!HelperProtocol.Parse("ADB_CLIP_V2 TEXT nope\n").Valid, "invalid size");
        Check(!HelperProtocol.Parse("ADB_CLIP_V2 IMAGE -1\n").Valid, "negative size");
        Check(!HelperProtocol.Parse("ADB_CLIP_V2 IMAGE 18000000\n").Valid, "oversize payload");
        Check(!HelperProtocol.Parse("ADB_CLIP_V2 IMAGE 999999999999999999999999\n").Valid, "overflow size");
        Check(!HelperProtocol.Parse("ADB_CLIP_V2 TEXT 1\nunknown\n").Valid, "unknown record");
    }

    private static void CheckAdbHelpers()
    {
        Check(string.Join(" ", AdbProtocol.MakeClipboardServiceCall(8)) == "service call clipboard 2 s16 com.android.shell", "SDK 8 service call");
        Check(string.Join(" ", AdbProtocol.MakeClipboardServiceCall(9)) == "service call clipboard 3 s16 com.android.shell", "SDK 9 service call");
        Check(string.Join(" ", AdbProtocol.MakeClipboardServiceCall(10)) == "service call clipboard 3 s16 com.android.shell i32 0", "SDK 10 service call");
        Check(string.Join(" ", AdbProtocol.MakeClipboardServiceCall(12)) == "service call clipboard 4 s16 com.android.shell i32 0", "SDK 12 service call");
        Check(string.Join(" ", AdbProtocol.MakeClipboardServiceCall(14)) == "service call clipboard 4 s16 com.android.shell s16  i32 0 i32 0", "SDK 14 service call");
        Check(AdbProtocol.MakeClipboardServiceCall(0).Count == 0, "unknown SDK call");
        Check(AdbProtocol.ShellSingleQuote("a'b") == "'a'\\''b'", "shell quote");
        Check(AdbProtocol.ShellSingleQuote("line1\nline2") == "'line1\nline2'", "multiline shell quote");
        Check(AdbProtocol.ExtractForegroundPackage("mResumedActivity: ActivityRecord{abc u0 com.example.app/.Main}") == "com.example.app", "foreground package");
        Check(AdbProtocol.ExtractForegroundPackage("mResumedActivity: null") == string.Empty, "null foreground package");
        var devices = AdbDeviceParser.Parse("List of devices attached\nabc123\tdevice product:sdk model:Pixel_8\ndef456\tunauthorized\n");
        Check(devices.Count == 2 && devices[0].IsOnline && devices[0].Model == "Pixel_8" && !devices[1].IsOnline, "ADB device parser");
    }

    private static void CheckParcel()
    {
        foreach (var sdk in new[] { 9, 14 }) CheckText(sdk);
        var empty = ParcelCodec.ParseClipboardResponse(new byte[8], 14);
        Check(empty.Success && empty.Empty, "empty parcel");
        var denied = new List<byte>();
        Put32(denied, 0xfffffffe);
        Put16(denied, "Unknown package");
        var deniedResult = ParcelCodec.ParseClipboardResponse(denied.ToArray(), 14);
        Check(!deniedResult.Success && deniedResult.Error.Contains("Unknown package"), "binder error");
        Check(!ParcelCodec.ParseClipboardResponse(new byte[] { 0, 0, 0 }, 14).Success, "truncated parcel");
        var nonText = MakeClip(14, "label", "not plain text", "image/png");
        Check(!ParcelCodec.ParseClipboardResponse(nonText.ToArray(), 14).Success, "non-text parcel rejected");
        Check(!ParcelCodec.DecodeServiceOutput("Result: Parcel(0000000g 00000000 '........')", out _, out _), "bad dump rejected");
        Check(ParcelCodec.DecodeServiceOutput("Result: Parcel(00000000 00000000 '........')", out var singleLine, out _), "single line dump");
        Check(singleLine.Length == 8 && ParcelCodec.ParseClipboardResponse(singleLine, 14).Success, "single line parcel");
    }

    private static void CheckText(int sdk)
    {
        var expected = "A\0€😋";
        var bytes = MakeClip(sdk, "METADATA MUST NOT BE COPIED", expected);
        var dump = Dump(bytes);
        Check(ParcelCodec.DecodeServiceOutput(dump, out var decoded, out _), "service dump decode");
        Check(decoded.SequenceEqual(bytes), "service dump round trip");
        var result = ParcelCodec.ParseClipboardResponse(decoded, sdk);
        Check(result.Success && !result.Empty && result.Text == expected, $"parcel text SDK {sdk}");
        Check(!result.Text.Contains("METADATA"), "metadata is not copied");
    }

    private static List<byte> MakeClip(int sdk, string label, string text, string mime = "text/plain")
    {
        var b = new List<byte>();
        Put32(b, 0);
        Put32(b, 1);
        if (sdk >= 11) PutChar8(b, Encoding.UTF8.GetBytes(label));
        else PutChar16(b, label);
        Put32(b, 1);
        Put16(b, mime);
        Put32(b, 0xffffffff);
        if (sdk >= 9) Put64(b, 0);
        if (sdk >= 12)
        {
            Put32(b, 0);
            Put32(b, 0);
            Put32(b, 0xffffffff);
        }
        Put32(b, 0);
        Put32(b, 1);
        if (sdk >= 11) PutChar8(b, ModifiedUtf8(text));
        else PutChar16(b, text);
        return b;
    }

    private static byte[] ModifiedUtf8(string value)
    {
        var output = new List<byte>();
        foreach (var ch in value)
        {
            var unit = (int)ch;
            if (unit < 0x80) output.Add((byte)unit);
            else if (unit < 0x800)
            {
                output.Add((byte)(0xc0 | (unit >> 6)));
                output.Add((byte)(0x80 | (unit & 0x3f)));
            }
            else
            {
                output.Add((byte)(0xe0 | (unit >> 12)));
                output.Add((byte)(0x80 | ((unit >> 6) & 0x3f)));
                output.Add((byte)(0x80 | (unit & 0x3f)));
            }
        }
        return output.ToArray();
    }

    private static string Dump(IReadOnlyList<byte> bytes)
    {
        var output = new StringBuilder("Result: Parcel(\n");
        for (var at = 0; at < bytes.Count; at += 16)
        {
            output.Append($"0x{at:x8}: ");
            for (var i = at; i < Math.Min(at + 16, bytes.Count); i += 4)
            {
                uint word = 0;
                for (var j = 0; j < 4 && i + j < bytes.Count; j++) word |= (uint)bytes[i + j] << (j * 8);
                output.Append($"{word:x8} ");
            }
            output.Append("'................'\n");
        }
        return output.Append(')').ToString();
    }

    private static void Put32(List<byte> b, uint value)
    {
        b.Add((byte)value);
        b.Add((byte)(value >> 8));
        b.Add((byte)(value >> 16));
        b.Add((byte)(value >> 24));
    }

    private static void Put64(List<byte> b, ulong value)
    {
        Put32(b, (uint)value);
        Put32(b, (uint)(value >> 32));
    }

    private static void Pad4(List<byte> b) { while (b.Count % 4 != 0) b.Add(0); }

    private static void Put16(List<byte> b, string value)
    {
        Put32(b, (uint)value.Length);
        foreach (var ch in value)
        {
            b.Add((byte)ch);
            b.Add((byte)((int)ch >> 8));
        }
        b.Add(0); b.Add(0); Pad4(b);
    }

    private static void Put8(List<byte> b, IReadOnlyList<byte> value)
    {
        Put32(b, (uint)value.Count);
        b.AddRange(value);
        b.Add(0); Pad4(b);
    }

    private static void PutChar16(List<byte> b, string value) { Put32(b, 1); Put16(b, value); }
    private static void PutChar8(List<byte> b, IReadOnlyList<byte> value) { Put32(b, 1); Put8(b, value); }
}
