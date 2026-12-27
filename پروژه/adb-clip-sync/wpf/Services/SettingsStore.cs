using System.Text;
using ADBClipboardSync.Models;
using Microsoft.Win32;

namespace ADBClipboardSync.Services;

public sealed class SettingsStore
{
    public static string DataDirectory => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "ADBClipSync");
    public static string SettingsPath => Path.Combine(DataDirectory, "settings.ini");

    public AppSettings Load()
    {
        var settings = new AppSettings();
        try
        {
            if (!File.Exists(SettingsPath)) return settings;
            var values = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            foreach (var raw in File.ReadLines(SettingsPath, Encoding.UTF8))
            {
                var line = raw.Trim();
                if (line.Length == 0 || line.StartsWith(';') || line.StartsWith('#') || line.StartsWith('[')) continue;
                var equals = line.IndexOf('=');
                if (equals <= 0) continue;
                values[line[..equals].Trim()] = line[(equals + 1)..].Trim();
            }
            if (values.TryGetValue("ADBPath", out var path)) settings.AdbPath = path;
            if (values.TryGetValue("IntervalMs", out var interval) && int.TryParse(interval, out var parsed)) settings.IntervalMs = parsed;
            if (values.TryGetValue("AutoStart", out var auto)) settings.AutoStart = ReadBool(auto);
            if (values.TryGetValue("InstallHelper", out var install)) settings.InstallHelper = ReadBool(install);
            if (values.TryGetValue("SyncImages", out var images)) settings.SyncImages = ReadBool(images);
            settings.Normalize();
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or FormatException)
        {
            // A damaged preference file must not prevent the app from starting.
        }
        return settings;
    }

    public void Save(AppSettings settings)
    {
        settings.Normalize();
        Directory.CreateDirectory(DataDirectory);
        var text = new StringBuilder()
            .AppendLine("[General]")
            .AppendLine($"ADBPath={settings.AdbPath}")
            .AppendLine($"IntervalMs={settings.IntervalMs}")
            .AppendLine($"AutoStart={(settings.AutoStart ? 1 : 0)}")
            .AppendLine($"InstallHelper={(settings.InstallHelper ? 1 : 0)}")
            .AppendLine($"SyncImages={(settings.SyncImages ? 1 : 0)}")
            .ToString();
        File.WriteAllText(SettingsPath, text, new UTF8Encoding(false));
    }

    private static bool ReadBool(string value) => value is "1" or "true" or "True" or "yes" or "Yes";
}

public static class StartupService
{
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";

    public static void SetAutoStart(bool enabled)
    {
        using var key = Registry.CurrentUser.CreateSubKey(RunKey, true);
        if (key is null) throw new InvalidOperationException("Could not open the Windows startup registry key.");
        if (!enabled)
        {
            key.DeleteValue("ADBClipSync", false);
            return;
        }
        var executable = Environment.ProcessPath
            ?? throw new InvalidOperationException("Could not determine the application path for startup.");
        key.SetValue("ADBClipSync", $"\"{executable}\"", RegistryValueKind.String);
    }
}
