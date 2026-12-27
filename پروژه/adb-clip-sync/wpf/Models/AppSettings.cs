namespace ADBClipboardSync.Models;

public sealed class AppSettings
{
    public string AdbPath { get; set; } = string.Empty;
    public int IntervalMs { get; set; } = 2000;
    public bool AutoStart { get; set; }
    public bool InstallHelper { get; set; } = true;
    public bool SyncImages { get; set; } = true;

    public AppSettings Clone() => new()
    {
        AdbPath = AdbPath,
        IntervalMs = IntervalMs,
        AutoStart = AutoStart,
        InstallHelper = InstallHelper,
        SyncImages = SyncImages,
    };

    public void Normalize()
    {
        AdbPath = AdbPath?.Trim() ?? string.Empty;
        IntervalMs = Math.Clamp(IntervalMs, 500, 30000);
    }
}
