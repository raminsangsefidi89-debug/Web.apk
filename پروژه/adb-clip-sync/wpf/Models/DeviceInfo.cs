namespace ADBClipboardSync.Models;

public sealed class DeviceInfo
{
    public string Serial { get; init; } = string.Empty;
    public string State { get; init; } = string.Empty;
    public string Model { get; init; } = string.Empty;
    public bool IsOnline => string.Equals(State, "device", StringComparison.Ordinal);
}

public static class AdbDeviceParser
{
    public static IReadOnlyList<DeviceInfo> Parse(string output)
    {
        var devices = new List<DeviceInfo>();
        var headerSeen = false;
        foreach (var rawLine in output.Replace("\r", string.Empty).Split('\n'))
        {
            var line = rawLine.Trim();
            if (!headerSeen)
            {
                if (line.Contains("List of devices attached", StringComparison.Ordinal))
                    headerSeen = true;
                continue;
            }
            if (line.Length == 0) continue;
            var split = line.IndexOfAny(new[] { '\t', ' ' });
            if (split <= 0) continue;
            var serial = line[..split];
            var rest = line[(split + 1)..].TrimStart();
            var stateEnd = rest.IndexOfAny(new[] { '\t', ' ' });
            var state = stateEnd < 0 ? rest : rest[..stateEnd];
            if (state is not ("device" or "unauthorized" or "offline" or "unknown")) continue;
            var model = string.Empty;
            var modelAt = line.IndexOf("model:", StringComparison.Ordinal);
            if (modelAt >= 0)
            {
                var value = line[(modelAt + 6)..];
                var end = value.IndexOf(' ');
                model = end < 0 ? value : value[..end];
            }
            devices.Add(new DeviceInfo { Serial = serial, State = state, Model = model });
        }
        return devices;
    }
}
