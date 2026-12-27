namespace ADBClipboardSync.Sync;

// Kept as a small facade so callers do not need to know the parser's implementation.
public static class SourceApp
{
    public static string ExtractForegroundPackage(string output) => AdbProtocol.ExtractForegroundPackage(output);
}
