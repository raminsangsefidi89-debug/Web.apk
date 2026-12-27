namespace ADBClipboardSync.Models;

public enum SyncAction
{
    None = 0,
    PushWindows = 1,
    PullAndroid = 2,
}

public sealed class SyncBaseline
{
    public ClipboardClip Windows { get; set; } = ClipboardClip.Empty();
    public ClipboardClip Android { get; set; } = ClipboardClip.Empty();
    public bool HasWindows { get; set; }
    public bool HasAndroid { get; set; }
    public bool RetryWindows { get; set; }
    public bool RetryAndroid { get; set; }
    public bool SuppressNextAndroidChange { get; set; }

    public SyncBaseline Clone() => new()
    {
        Windows = Windows.Clone(),
        Android = Android.Clone(),
        HasWindows = HasWindows,
        HasAndroid = HasAndroid,
        RetryWindows = RetryWindows,
        RetryAndroid = RetryAndroid,
        SuppressNextAndroidChange = SuppressNextAndroidChange,
    };

    public void CopyFrom(SyncBaseline other)
    {
        Windows = other.Windows.Clone();
        Android = other.Android.Clone();
        HasWindows = other.HasWindows;
        HasAndroid = other.HasAndroid;
        RetryWindows = other.RetryWindows;
        RetryAndroid = other.RetryAndroid;
        SuppressNextAndroidChange = other.SuppressNextAndroidChange;
    }
}

public sealed class SyncChanges
{
    public bool Windows { get; set; }
    public bool Android { get; set; }
    public bool FirstSight { get; set; }
}

public static class SyncPlanner
{
    public static SyncChanges GetChanges(
        SyncBaseline baseline,
        ClipboardClip windows,
        ClipboardClip android)
    {
        return new SyncChanges
        {
            FirstSight = !baseline.HasAndroid,
            Windows = baseline.HasWindows && !windows.SameAs(baseline.Windows),
            Android = baseline.HasAndroid
                && !baseline.SuppressNextAndroidChange
                && !android.SameAs(baseline.Android),
        };
    }

    public static SyncAction ChooseAction(
        SyncChanges changes,
        SyncBaseline baseline,
        ClipboardClip windows,
        ClipboardClip android,
        bool windowsRequested = false,
        bool androidRequested = false)
    {
        if (windowsRequested) return windows.HasContent ? SyncAction.PushWindows : SyncAction.None;
        if (androidRequested) return android.HasContent ? SyncAction.PullAndroid : SyncAction.None;
        if (changes.Windows && changes.Android)
            return windows.HasContent ? SyncAction.PushWindows : SyncAction.None;
        if (changes.Windows) return windows.HasContent ? SyncAction.PushWindows : SyncAction.None;
        if (changes.Android) return android.HasContent ? SyncAction.PullAndroid : SyncAction.None;
        if (baseline.RetryWindows && windows.HasContent) return SyncAction.PushWindows;
        if (baseline.RetryAndroid && android.HasContent) return SyncAction.PullAndroid;
        if (changes.FirstSight)
        {
            if (android.HasContent && (!windows.HasContent || !android.SameAs(windows)))
                return SyncAction.PullAndroid;
            if (windows.HasContent && !android.HasContent) return SyncAction.PushWindows;
        }
        return SyncAction.None;
    }

    public static bool ShouldPreserveBaselineForManualRequest(
        bool androidRequest, bool targetAvailable, bool isTarget, bool readSuccess)
        => androidRequest && readSuccess && (!targetAvailable || !isTarget);

    public static ClipboardClip FilterForSettings(ClipboardClip input, bool syncImages)
    {
        if (syncImages) return input.Clone();
        var result = input.Clone();
        result.HasImage = false;
        result.ImageEncoding = ImageEncoding.None;
        result.ImageBytes = Array.Empty<byte>();
        return result;
    }
}
