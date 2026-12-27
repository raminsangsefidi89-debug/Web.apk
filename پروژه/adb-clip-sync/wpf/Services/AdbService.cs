using System.Text;
using ADBClipboardSync.Models;
using ADBClipboardSync.Sync;

namespace ADBClipboardSync.Services;

public sealed record AndroidClipboardReadResult
{
    public bool Success { get; init; }
    public bool Empty { get; init; }
    public bool HelperFailed { get; init; }
    public string Method { get; init; } = string.Empty;
    public string Error { get; init; } = string.Empty;
    public ClipboardClip Clip { get; init; } = ClipboardClip.Empty();
}

public sealed class ClipboardWriteResult
{
    public bool Success { get; init; }
    public string Error { get; init; } = string.Empty;
}

/// <summary>All ADB/process work lives here. No ADB call is made from XAML or
/// owner-drawn UI code, which keeps the new interface straightforward to maintain.</summary>
public sealed class AdbService
{
    private const string RemoteText = "/data/local/tmp/adb_clip_text.txt";
    private const string RemoteImage = "/data/local/tmp/adb_clip_image.bin";
    private const string RemoteUploadText = "/data/local/tmp/adb_clip_upload_text.txt";
    private const string RemoteUploadImage = "/data/local/tmp/adb_clip_upload_image.bin";
    private static readonly UTF8Encoding Utf8 = new(false, true);
    private bool _toolsPrepared;

    public static string ToolsDirectory => Path.Combine(SettingsStore.DataDirectory, "tools");
    public static string BundledToolsDirectory => Path.Combine(AppContext.BaseDirectory, "tools", "windows-x64");

    private static string[] PayloadFiles => new[]
    {
        "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll", "libwinpthread-1.dll",
        "NOTICE.txt", "clip.jar", "clip", "CLIP-LICENSE.txt",
    };

    public string Prepare(string configuredPath)
    {
        if (Directory.Exists(BundledToolsDirectory) && !_toolsPrepared)
        {
            EnsureTools();
            _toolsPrepared = true;
        }
        return FindAdb(configuredPath);
    }

    public void EnsureTools()
    {
        if (!Directory.Exists(BundledToolsDirectory))
            throw new FileNotFoundException("The bundled ADB tools folder is missing.", BundledToolsDirectory);
        Directory.CreateDirectory(ToolsDirectory);
        foreach (var name in PayloadFiles)
        {
            var source = Path.Combine(BundledToolsDirectory, name);
            if (!File.Exists(source)) continue;
            var destination = Path.Combine(ToolsDirectory, name);
            if (!string.Equals(Path.GetFullPath(source), Path.GetFullPath(destination), StringComparison.OrdinalIgnoreCase))
                File.Copy(source, destination, overwrite: true);
        }
        _toolsPrepared = true;
    }

    public string FindAdb(string configuredPath)
    {
        if (!string.IsNullOrWhiteSpace(configuredPath) && File.Exists(configuredPath)) return configuredPath;
        var bundled = Path.Combine(ToolsDirectory, "adb.exe");
        if (File.Exists(bundled)) return bundled;
        bundled = Path.Combine(BundledToolsDirectory, "adb.exe");
        if (File.Exists(bundled)) return bundled;
        foreach (var variable in new[] { "ANDROID_HOME", "ANDROID_SDK_ROOT" })
        {
            var root = Environment.GetEnvironmentVariable(variable);
            if (string.IsNullOrWhiteSpace(root)) continue;
            var candidate = Path.Combine(root, "platform-tools", "adb.exe");
            if (File.Exists(candidate)) return candidate;
        }
        var path = Environment.GetEnvironmentVariable("PATH") ?? string.Empty;
        foreach (var directory in path.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
        {
            var candidate = Path.Combine(directory.Trim(), "adb.exe");
            if (File.Exists(candidate)) return candidate;
        }
        throw new FileNotFoundException("ADB was not found. Use Settings to select adb.exe.");
    }

    public async Task<IReadOnlyList<DeviceInfo>> GetDevicesAsync(string adb)
    {
        var process = await RunAsync(adb, new[] { "devices", "-l" }, 6000).ConfigureAwait(false);
        if (!process.Succeeded)
            throw new InvalidOperationException("Could not query ADB devices: " + Detail(process));
        return AdbDeviceParser.Parse(process.Output);
    }

    public async Task<int> GetSdkVersionAsync(string adb, string serial)
    {
        var process = await RunAsync(adb, new[] { "-s", serial, "shell", "getprop", "ro.build.version.sdk" }, 5000).ConfigureAwait(false);
        return process.Succeeded && int.TryParse(process.Output.Trim(), out var sdk) ? sdk : 0;
    }

    public async Task InstallHelperAsync(string adb, string serial)
    {
        EnsureTools();
        await PushFileAsync(adb, serial, Path.Combine(ToolsDirectory, "clip.jar"), "/data/local/tmp/clip.jar", 15000).ConfigureAwait(false);
        await PushFileAsync(adb, serial, Path.Combine(ToolsDirectory, "clip"), "/data/local/tmp/adb_clip_sync", 10000).ConfigureAwait(false);
        var chmod = await RunAsync(adb, new[] { "-s", serial, "shell", "chmod", "755", "/data/local/tmp/adb_clip_sync" }, 5000).ConfigureAwait(false);
        if (!chmod.Succeeded) throw new InvalidOperationException("Could not make the clipboard helper executable: " + Detail(chmod));
    }

    public async Task<AndroidClipboardReadResult> ReadClipboardAsync(
        string adb, string serial, bool installHelper)
    {
        string? installError = null;
        if (installHelper)
        {
            try { await InstallHelperAsync(adb, serial).ConfigureAwait(false); }
            catch (Exception ex) { installError = ex.Message; }
        }

        var helper = await ReadWithHelperAsync(adb, serial).ConfigureAwait(false);
        if (helper.Success) return helper;
        // A v2 protocol error is meaningful (often an image permission error);
        // do not hide it by falling back to an older text-only value.
        if (helper.Method == "helper-v2") return helper;

        var sdk = await GetSdkVersionAsync(adb, serial).ConfigureAwait(false);
        var direct = await ReadWithServiceAsync(adb, serial, sdk).ConfigureAwait(false);
        direct = direct with { HelperFailed = true };
        if (direct.Success) return direct;
        var helperFailure = helper.Error;
        if (!string.IsNullOrWhiteSpace(installError))
            helperFailure = string.IsNullOrWhiteSpace(helperFailure) ? installError : installError + "; " + helperFailure;
        if (!string.IsNullOrWhiteSpace(helperFailure))
            direct = direct with { Error = "Helper: " + helperFailure + "; Direct ADB: " + direct.Error };
        return direct;
    }

    public async Task<ClipboardWriteResult> WriteClipboardAsync(
        string adb, string serial, ClipboardClip clip, bool installHelper)
    {
        if (installHelper)
        {
            try { await InstallHelperAsync(adb, serial).ConfigureAwait(false); }
            catch (Exception ex) { return new ClipboardWriteResult { Error = ex.Message }; }
        }
        return await WriteWithHelperAsync(adb, serial, clip).ConfigureAwait(false);
    }

    public async Task<string> GetForegroundAppAsync(string adb, string serial)
    {
        string[][] commands =
        {
            new[] { "dumpsys", "activity", "activities" },
            new[] { "dumpsys", "window", "windows" },
            new[] { "dumpsys", "window" },
        };
        foreach (var command in commands)
        {
            var arguments = new List<string> { "-s", serial, "shell" };
            arguments.AddRange(command);
            var process = await RunAsync(adb, arguments, 5000).ConfigureAwait(false);
            if (!process.Succeeded) continue;
            var package = AdbProtocol.ExtractForegroundPackage(process.Output);
            if (package.Length > 0) return package;
        }
        return "Unknown app";
    }

    private async Task<AndroidClipboardReadResult> ReadWithHelperAsync(string adb, string serial)
    {
        var process = await RunAsync(adb, new[] { "-s", serial, "shell", "/data/local/tmp/adb_clip_sync" }, 15000).ConfigureAwait(false);
        var protocolOffset = HelperProtocol.FindProtocolOffset(process.Output);
        var method = protocolOffset >= 0 ? "helper-v2" : "helper";
        if (!process.Succeeded || HelperHasError(process))
            return new AndroidClipboardReadResult { Method = method, Error = HelperErrorText(process, "The on-device clipboard helper is unavailable or failed.") };

        if (protocolOffset < 0)
        {
            // Compatibility with the original v1 helper, which printed plain text.
            var text = process.Output.TrimEnd('\r', '\n');
            var legacyClip = ClipboardClip.FromText(text);
            return new AndroidClipboardReadResult { Success = true, Empty = legacyClip.IsEmpty, Method = "helper-v1", Clip = legacyClip };
        }

        var parsed = HelperProtocol.Parse(HelperProtocol.Payload(process.Output));
        if (!HelperProtocol.IsReadResponse(parsed))
            return new AndroidClipboardReadResult { Method = "helper-v2", Error = HelperErrorText(process, "The Android helper returned an invalid clip response.") };

        var clip = new ClipboardClip();
        try
        {
            foreach (var record in parsed.Records)
            {
                if (record.Type == HelperRecordType.Empty) continue;
                if (record.Type is not (HelperRecordType.Text or HelperRecordType.Image)) continue;
                var image = record.Type == HelperRecordType.Image;
                var remote = image ? RemoteImage : RemoteText;
                var local = NewLocalTransferPath(image ? ".img" : ".txt");
                try
                {
                    if (File.Exists(local)) File.Delete(local);
                    var pull = await RunAsync(adb, new[] { "-s", serial, "pull", remote, local }, 20000).ConfigureAwait(false);
                    if (!pull.Succeeded || !File.Exists(local))
                        return new AndroidClipboardReadResult { Method = "helper-v2", Error = image ? "Could not pull the Android clipboard image." : "Could not pull the Android clipboard text." };
                    var length = new FileInfo(local).Length;
                    if (length != (long)record.Size || length > ClipboardClip.MaximumPayloadBytes)
                        return new AndroidClipboardReadResult { Method = "helper-v2", Error = "The Android clipboard transfer has an invalid size." };
                    var bytes = await File.ReadAllBytesAsync(local).ConfigureAwait(false);
                    if (image)
                    {
                        clip.HasImage = true;
                        clip.ImageEncoding = ImageEncoding.Encoded;
                        clip.ImageBytes = bytes;
                    }
                    else
                    {
                        clip.HasText = true;
                        clip.TextUtf8 = Utf8.GetString(bytes);
                    }
                }
                finally
                {
                    try { if (File.Exists(local)) File.Delete(local); } catch { }
                }
            }
        }
        catch (Exception ex)
        {
            return new AndroidClipboardReadResult { Method = "helper-v2", Error = "Could not read the Android clipboard transfer: " + ex.Message };
        }
        finally
        {
            _ = RunAsync(adb, new[] { "-s", serial, "shell", "rm", "-f", RemoteText, RemoteImage }, 3000);
        }
        return new AndroidClipboardReadResult { Success = true, Empty = clip.IsEmpty, Method = "helper-v2", Clip = clip };
    }

    private async Task<AndroidClipboardReadResult> ReadWithServiceAsync(string adb, string serial, int sdk)
    {
        if (sdk <= 0) return new AndroidClipboardReadResult { Error = "Could not determine the Android SDK version for the direct ADB fallback." };
        var arguments = new List<string> { "-s", serial, "shell" };
        arguments.AddRange(AdbProtocol.MakeClipboardServiceCall(sdk));
        var process = await RunAsync(adb, arguments, 10000).ConfigureAwait(false);
        if (!process.Started || process.TimedOut) return new AndroidClipboardReadResult { Error = "ADB clipboard command timed out or could not start." };
        if (process.ExitCode != 0) return new AndroidClipboardReadResult { Error = "ADB clipboard command failed: " + Detail(process) };
        if (!AdbProtocol.IsAdbStartupDiagnostic(process.Error))
            return new AndroidClipboardReadResult { Error = "ADB clipboard command returned an error: " + process.Error.Trim() };
        if (!ParcelCodec.DecodeServiceOutput(process.Output + "\n" + process.Error, out var bytes, out var decodeError))
            return new AndroidClipboardReadResult { Error = decodeError };
        var parsed = ParcelCodec.ParseClipboardResponse(bytes, sdk);
        var clip = ClipboardClip.FromText(parsed.Success ? parsed.Text : string.Empty);
        return new AndroidClipboardReadResult
        {
            Success = parsed.Success,
            Empty = parsed.Empty,
            Method = "ADB service",
            Error = parsed.Error,
            Clip = clip,
        };
    }

    private async Task<ClipboardWriteResult> WriteWithHelperAsync(string adb, string serial, ClipboardClip clip)
    {
        if (!clip.HasContent) return new ClipboardWriteResult { Error = "Empty clips are not written to the Android clipboard." };
        var hasText = clip.HasText && !string.IsNullOrEmpty(clip.TextUtf8);
        var hasImage = clip.HasImage;
        byte[]? encodedImage = null;
        try
        {
            if (hasImage)
            {
                encodedImage = clip.ImageEncoding == ImageEncoding.Dib
                    ? ImageCodec.EncodePng(ImageCodec.Decode(clip.ImageBytes, clip.ImageEncoding))
                    : clip.ImageBytes.ToArray();
                if (encodedImage.Length == 0 || encodedImage.Length > ClipboardClip.MaximumPayloadBytes)
                    return new ClipboardWriteResult { Error = "The clipboard image is empty or too large." };
            }
            Directory.CreateDirectory(Path.Combine(ToolsDirectory, "temp"));
            var textLocal = hasText ? NewLocalTransferPath(".txt") : string.Empty;
            var imageLocal = hasImage ? NewLocalTransferPath(".img") : string.Empty;
            try
            {
                if (hasText) await File.WriteAllBytesAsync(textLocal, Utf8.GetBytes(clip.TextUtf8)).ConfigureAwait(false);
                if (hasImage && encodedImage is not null) await File.WriteAllBytesAsync(imageLocal, encodedImage).ConfigureAwait(false);
                if (hasText) await PushFileAsync(adb, serial, textLocal, RemoteUploadText, 20000).ConfigureAwait(false);
                if (hasImage) await PushFileAsync(adb, serial, imageLocal, RemoteUploadImage, 20000).ConfigureAwait(false);
                var command = hasText && hasImage
                    ? $"/data/local/tmp/adb_clip_sync write-both {AdbProtocol.ShellSingleQuote(RemoteUploadText)} {AdbProtocol.ShellSingleQuote(RemoteUploadImage)}"
                    : hasText
                        ? $"/data/local/tmp/adb_clip_sync write-text {AdbProtocol.ShellSingleQuote(RemoteUploadText)}"
                        : $"/data/local/tmp/adb_clip_sync write-image {AdbProtocol.ShellSingleQuote(RemoteUploadImage)}";
                var process = await RunAsync(adb, new[] { "-s", serial, "shell", command }, 20000).ConfigureAwait(false);
                if (!process.Succeeded || HelperHasError(process))
                    return new ClipboardWriteResult { Error = HelperErrorText(process, "The Android helper could not write the clipboard.") };
                var parsed = HelperProtocol.Parse(HelperProtocol.Payload(process.Output));
                var expected = hasText && hasImage ? "OK BOTH" : hasText ? "OK TEXT" : "OK IMAGE";
                if (!HelperProtocol.IsWriteResponse(parsed, expected))
                    return new ClipboardWriteResult { Error = "The Android helper returned an invalid or unexpected write response." };
                return new ClipboardWriteResult { Success = true };
            }
            finally
            {
                TryDelete(textLocal);
                TryDelete(imageLocal);
                _ = RunAsync(adb, new[] { "-s", serial, "shell", "rm", "-f", RemoteUploadText, RemoteUploadImage }, 3000);
            }
        }
        catch (Exception ex)
        {
            return new ClipboardWriteResult { Error = "Could not prepare the Android clipboard upload: " + ex.Message };
        }
    }

    private async Task PushFileAsync(string adb, string serial, string local, string remote, int timeoutMs)
    {
        if (!File.Exists(local)) throw new FileNotFoundException("The clipboard transfer file is missing.", local);
        var process = await RunAsync(adb, new[] { "-s", serial, "push", local, remote }, timeoutMs).ConfigureAwait(false);
        if (!process.Succeeded) throw new InvalidOperationException($"Could not upload {Path.GetFileName(remote)}: {Detail(process)}");
    }

    private static Task<ProcessResult> RunAsync(string adb, IReadOnlyList<string> arguments, int timeoutMs)
        => ProcessRunner.RunAsync(adb, arguments, timeoutMs);

    private static string NewLocalTransferPath(string extension)
    {
        var directory = Path.Combine(ToolsDirectory, "temp");
        Directory.CreateDirectory(directory);
        return Path.Combine(directory, Guid.NewGuid().ToString("N") + extension);
    }

    private static void TryDelete(string path)
    {
        try { if (!string.IsNullOrEmpty(path) && File.Exists(path)) File.Delete(path); } catch { }
    }

    private static bool HelperHasError(ProcessResult process)
    {
        if (HelperProtocol.FindProtocolOffset(process.Output) >= 0)
            return !HelperProtocol.Parse(HelperProtocol.Payload(process.Output)).Valid;
        return !AdbProtocol.IsAdbStartupDiagnostic(process.Error) || AdbProtocol.LooksLikeHelperError(process.Output);
    }

    private static string HelperErrorText(ProcessResult process, string fallback)
    {
        var parsed = HelperProtocol.Parse(HelperProtocol.Payload(process.Output));
        var detail = parsed.HasError ? parsed.Error : process.Error.Trim();
        if (detail.Length == 0) detail = process.Output.Trim();
        if (detail.Length > 600) detail = detail[..600] + "...";
        return detail.Length == 0 ? fallback : fallback + ": " + detail;
    }

    private static string Detail(ProcessResult process)
    {
        var detail = !string.IsNullOrWhiteSpace(process.Error) ? process.Error.Trim() : process.Output.Trim();
        if (detail.Length > 600) detail = detail[..600] + "...";
        return detail.Length == 0 ? $"ADB exited with code {process.ExitCode}." : detail;
    }
}
