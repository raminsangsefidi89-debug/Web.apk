using System.Text;
using System.Text.RegularExpressions;

namespace ADBClipboardSync.Sync;

public static class AdbProtocol
{
    public static IReadOnlyList<string> MakeClipboardServiceCall(int sdk)
    {
        if (sdk <= 0) return Array.Empty<string>();
        var call = new List<string> { "service", "call", "clipboard" };
        if (sdk <= 8) call.AddRange(new[] { "2", "s16", "com.android.shell" });
        else if (sdk == 9) call.AddRange(new[] { "3", "s16", "com.android.shell" });
        else if (sdk <= 11) call.AddRange(new[] { "3", "s16", "com.android.shell", "i32", "0" });
        else if (sdk <= 13) call.AddRange(new[] { "4", "s16", "com.android.shell", "i32", "0" });
        else call.AddRange(new[] { "4", "s16", "com.android.shell", "s16", "", "i32", "0", "i32", "0" });
        return call;
    }

    public static string ShellSingleQuote(string value) => "'" + value.Replace("'", "'\\''") + "'";

    public static string MakeHelperWriteCommand(string text)
        => "/data/local/tmp/adb_clip_sync " + ShellSingleQuote(text);

    public static bool IsPackageName(string value)
    {
        if (value.Length < 3 || value.StartsWith('.') || value.EndsWith('.')) return false;
        var hasDot = false;
        var segmentStart = 0;
        for (var i = 0; i <= value.Length; i++)
        {
            if (i != value.Length && value[i] != '.') continue;
            if (i == segmentStart) return false;
            if (!char.IsAsciiLetter(value[segmentStart]) && value[segmentStart] != '_') return false;
            for (var j = segmentStart; j < i; j++)
                if (!char.IsAsciiLetterOrDigit(value[j]) && value[j] != '_') return false;
            if (i != value.Length)
            {
                hasDot = true;
                segmentStart = i + 1;
            }
        }
        return hasDot;
    }

    public static string PackageFromActivityLine(string line)
    {
        var slash = line.IndexOf('/');
        while (slash >= 0)
        {
            var start = slash;
            while (start > 0)
            {
                var ch = line[start - 1];
                if (!char.IsAsciiLetterOrDigit(ch) && ch is not ('_' or '.' or '$')) break;
                start--;
            }
            var candidate = line[start..slash];
            if (IsPackageName(candidate)) return candidate;
            slash = line.IndexOf('/', slash + 1);
        }
        return string.Empty;
    }

    public static string ExtractForegroundPackage(string output)
    {
        string[] markers = { "mResumedActivity", "topResumedActivity", "mFocusedApp", "mCurrentFocus", "mFocusedActivity", "mLastPausedActivity" };
        foreach (var marker in markers)
        {
            var at = output.IndexOf(marker, StringComparison.Ordinal);
            while (at >= 0)
            {
                var end = output.IndexOf('\n', at);
                var line = end < 0 ? output[at..] : output[at..end];
                var package = PackageFromActivityLine(line);
                if (package.Length > 0) return package;
                at = output.IndexOf(marker, at + marker.Length, StringComparison.Ordinal);
            }
        }
        return string.Empty;
    }

    public static bool IsAdbStartupDiagnostic(string error)
    {
        var message = error.Trim().ToLowerInvariant();
        if (message.Length == 0) return true;
        var found = false;
        foreach (var raw in message.Split('\n'))
        {
            var line = raw.Trim();
            if (line.Length == 0) continue;
            if (!line.Contains("daemon started successfully") && !line.Contains("daemon already running") && !line.Contains("adb server version")) return false;
            found = true;
        }
        return found;
    }

    public static bool LooksLikeHelperError(string output)
    {
        var message = output.Trim().ToLowerInvariant();
        string[] exact = { "unknown package", "permission denied", "securityexception", "not found", "no such file or directory", "failed to connect", "error" };
        if (exact.Contains(message)) return true;
        return message.Contains("exception") || message.Contains("java.lang.") || message.Contains("android.os.")
            || output.Contains("\n\tat ") || output.Contains("\nat ");
    }

    public static bool IsUsbAuthorizationError(string text)
    {
        var value = text.ToLowerInvariant();
        return value.Contains("unauthorized") || value.Contains("offline") || value.Contains("no permissions") || value.Contains("permission denied");
    }
}
