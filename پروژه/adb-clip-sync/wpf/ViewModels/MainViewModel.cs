using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Runtime.CompilerServices;
using System.Windows.Input;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using ADBClipboardSync.Models;
using ADBClipboardSync.Services;
using ADBClipboardSync.Sync;
using Microsoft.Win32;

namespace ADBClipboardSync.ViewModels;

public sealed class MainViewModel : INotifyPropertyChanged, IDisposable
{
    private sealed class DeviceState
    {
        public DeviceState(DeviceViewModel view) => View = view;
        public DeviceViewModel View { get; }
        public SyncBaseline Baseline { get; } = new();
        public bool Known { get; set; }
        public bool HelperFailed { get; set; }
        public bool WasBlocked { get; set; }
        public int Sdk { get; set; }
    }

    private sealed class Observation
    {
        public required DeviceState State { get; init; }
        public required string Serial { get; init; }
        public ClipboardClip AndroidClip { get; set; } = ClipboardClip.Empty();
        public SyncChanges Changes { get; set; } = new();
        public SyncAction Action { get; set; }
        public bool ReadSuccess { get; set; }
        public bool InstallHelper { get; set; }
        public bool PreserveBaseline { get; set; }
        public SyncBaseline PreservedBaseline { get; set; } = new();
        public bool Broadcast { get; set; }
        public bool Conflict { get; set; }
    }

    private readonly AdbService _adb = new();
    private readonly WindowsClipboardService _windows = new();
    private readonly SettingsStore _settingsStore = new();
    private readonly DispatcherTimer _timer;
    private readonly Dictionary<string, DeviceState> _states = new(StringComparer.Ordinal);
    private readonly HashSet<string> _usbPrompted = new(StringComparer.Ordinal);
    private readonly HashSet<string> _logKeys = new(StringComparer.Ordinal);
    private AppSettings _settings;
    private bool _pollInProgress;
    private bool _pollAgain;
    private bool _pushRequested;
    private bool _pullRequested;
    private string? _pullSerial;
    private bool _disposed;
    private bool _initialized;
    private bool _isMonitoring;
    private string _statusText = "Monitoring: OFF";
    private string _adbError = string.Empty;
    private string _windowsText = string.Empty;
    private string _windowsImageInfo = "No image in clipboard";
    private ClipboardClip _windowsClip = ClipboardClip.Empty();
    private BitmapSource? _windowsImage;
    private DeviceViewModel? _selectedDevice;

    public MainViewModel()
    {
        _settings = _settingsStore.Load();
        _timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(_settings.IntervalMs) };
        _timer.Tick += OnTimerTick;
        StartStopCommand = new RelayCommand(_ => StartStop());
        ScanCommand = new RelayCommand(_ => RequestPoll());
        SyncNowCommand = new RelayCommand(_ => RequestPoll(pushWindows: true));
        CopyToWindowsCommand = new RelayCommand(_ =>
        {
            if (SelectedDevice is null) AddLog("Select an Android device before choosing Copy to Windows.");
            else RequestPoll(pullAndroid: SelectedDevice.Serial);
        });
        SaveImageCommand = new RelayCommand(_ => SaveImage());
    }

    public ObservableCollection<DeviceViewModel> Devices { get; } = new();
    public ObservableCollection<LogEntry> Logs { get; } = new();
    public ICommand StartStopCommand { get; }
    public ICommand ScanCommand { get; }
    public ICommand SyncNowCommand { get; }
    public ICommand CopyToWindowsCommand { get; }
    public ICommand SaveImageCommand { get; }

    public bool IsMonitoring
    {
        get => _isMonitoring;
        private set { if (SetProperty(ref _isMonitoring, value)) OnPropertyChanged(nameof(MonitoringButtonText)); }
    }
    public string MonitoringButtonText => IsMonitoring ? "Stop" : "Start";
    public string StatusText { get => _statusText; private set => SetProperty(ref _statusText, value); }
    public string AdbError { get => _adbError; private set => SetProperty(ref _adbError, value); }
    public string WindowsText { get => _windowsText; private set => SetProperty(ref _windowsText, value); }
    public string WindowsImageInfo { get => _windowsImageInfo; private set => SetProperty(ref _windowsImageInfo, value); }
    public BitmapSource? WindowsImage { get => _windowsImage; private set => SetProperty(ref _windowsImage, value); }
    public DeviceViewModel? SelectedDevice
    {
        get => _selectedDevice;
        set => SetProperty(ref _selectedDevice, value);
    }
    public AppSettings Settings => _settings.Clone();
    public string Version => "2.0.0";

    public event PropertyChangedEventHandler? PropertyChanged;
    public event Action<string>? UsbDebuggingRequested;
    public event Action<string, string>? NotificationRequested;

    public void Initialize()
    {
        if (_initialized) return;
        _initialized = true;
        AddLog("ADB Clipboard Sync WPF 2.0 started.");
        StartMonitoring();
    }

    public void ApplySettings(AppSettings settings)
    {
        settings.Normalize();
        _settingsStore.Save(settings);
        StartupService.SetAutoStart(settings.AutoStart);
        _settings = settings.Clone();
        _timer.Interval = TimeSpan.FromMilliseconds(_settings.IntervalMs);
        AddLog("Settings saved. USB synchronization will use these values.");
        RequestPoll();
    }

    public void Dispose()
    {
        if (_disposed) return;
        _disposed = true;
        _timer.Stop();
        _timer.Tick -= OnTimerTick;
    }

    private void StartStop()
    {
        if (IsMonitoring) StopMonitoring();
        else StartMonitoring();
    }

    private void StartMonitoring()
    {
        EnsureMonitoring();
        RequestPoll();
    }

    private void EnsureMonitoring()
    {
        if (IsMonitoring) return;
        IsMonitoring = true;
        AddLog("Monitoring started. USB devices are rescanned automatically.");
        _timer.Interval = TimeSpan.FromMilliseconds(_settings.IntervalMs);
        _timer.Start();
    }

    private void StopMonitoring()
    {
        _timer.Stop();
        IsMonitoring = false;
        AddLog("Monitoring stopped.");
        RefreshStatus();
    }

    private async void OnTimerTick(object? sender, EventArgs e) => await PollAsync();

    private void RequestPoll(bool pushWindows = false, string? pullAndroid = null)
    {
        if (pushWindows) _pushRequested = true;
        if (pullAndroid is not null)
        {
            _pullRequested = true;
            _pullSerial = pullAndroid;
        }
        EnsureMonitoring();
        if (_pollInProgress)
        {
            _pollAgain = true;
            return;
        }
        _ = PollAsync();
    }

    private async Task PollAsync()
    {
        if (_disposed) return;
        if (_pollInProgress)
        {
            _pollAgain = true;
            return;
        }
        _pollInProgress = true;
        try
        {
            do
            {
                _pollAgain = false;
                var push = _pushRequested;
                var pull = _pullRequested;
                var serial = _pullSerial;
                _pushRequested = false;
                _pullRequested = false;
                _pullSerial = null;
                await PollOnceAsync(push, pull, serial);
            } while (_pollAgain || _pushRequested || _pullRequested);
        }
        catch (Exception ex)
        {
            AdbError = ex.Message;
            AddLog(ex.Message);
            RefreshStatus();
        }
        finally
        {
            _pollInProgress = false;
            if (!_disposed && (_pollAgain || _pushRequested || _pullRequested)) _ = PollAsync();
        }
    }

    private async Task PollOnceAsync(bool pushWindows, bool pullAndroid, string? requestedSerial)
    {
        var settings = _settings.Clone();
        string adb;
        try
        {
            adb = await Task.Run(() => _adb.Prepare(settings.AdbPath));
            AdbError = string.Empty;
        }
        catch (Exception ex)
        {
            AdbError = ex.Message;
            foreach (var state in _states.Values)
            {
                state.View.State = "ADB unavailable";
                state.View.Detail = ex.Message;
            }
            AddLog(ex.Message);
            RefreshStatus();
            return;
        }

        // This method resumes on the WPF dispatcher, so Clipboard remains on an STA thread.
        var windowsRead = _windows.Read();
        var windowsClip = windowsRead.Success ? windowsRead.Clip.Clone() : ClipboardClip.Empty();
        if (windowsRead.Success) UpdateWindowsPreview(windowsClip);
        IReadOnlyList<DeviceInfo> connected;
        try { connected = await _adb.GetDevicesAsync(adb); }
        catch (Exception ex)
        {
            AdbError = ex.Message;
            AddLog(ex.Message);
            RefreshStatus();
            return;
        }
        UpdateDeviceList(connected);
        if (!windowsRead.Success)
        {
            foreach (var info in connected.Where(d => d.IsOnline))
            {
                if (_states.TryGetValue(info.Serial, out var state))
                {
                    state.View.State = "Clipboard error";
                    state.View.Detail = windowsRead.Error;
                }
            }
            RefreshStatus();
            return;
        }

        var observations = new List<Observation>();
        foreach (var info in connected.Where(d => d.IsOnline))
        {
            if (!_states.TryGetValue(info.Serial, out var state)) continue;
            var known = state.Known;
            var retryHelper = settings.InstallHelper && (!known || state.HelperFailed || state.WasBlocked);
            if (state.Sdk == 0)
            {
                state.Sdk = await _adb.GetSdkVersionAsync(adb, info.Serial);
                state.View.Sdk = state.Sdk;
            }
            var read = await _adb.ReadClipboardAsync(adb, info.Serial, retryHelper);
            state.HelperFailed = read.HelperFailed;
            state.Known = true;
            var observation = new Observation { State = state, Serial = info.Serial, InstallHelper = retryHelper };
            if (!read.Success)
            {
                state.View.State = "Blocked / error";
                state.View.Detail = string.IsNullOrWhiteSpace(read.Error) ? "Clipboard access failed" : read.Error;
                if (AdbProtocol.IsUsbAuthorizationError(state.View.Detail))
                    RequestUsbPrompt(info.Serial, $"{info.Serial}: {state.View.Detail}. Enable USB debugging and authorize this computer on the phone.");
                AddLogOnce(state, info.Serial + ": " + state.View.Detail);
                observations.Add(observation);
                continue;
            }
            observation.ReadSuccess = true;
            observation.AndroidClip = read.Clip.Clone();
            observation.Changes = SyncPlanner.GetChanges(state.Baseline, windowsClip, observation.AndroidClip);
            state.Baseline.SuppressNextAndroidChange = false;
            observation.Action = SyncPlanner.ChooseAction(observation.Changes, state.Baseline, windowsClip, observation.AndroidClip);
            state.View.LastClip = observation.AndroidClip.Preview();
            observations.Add(observation);
        }

        if (observations.Count == 0)
        {
            if (!connected.Any(d => d.IsOnline)) RequestUsbPrompt("No online Android device is connected. Enable USB debugging on your phone.");
            RefreshStatus();
            return;
        }

        var primary = -1;
        var conflict = false;
        var automaticHold = false;
        if (pullAndroid)
        {
            foreach (var observation in observations) observation.Action = SyncAction.None;
            primary = observations.FindIndex(o => o.ReadSuccess && (string.IsNullOrEmpty(requestedSerial) || o.Serial == requestedSerial));
            if (primary < 0 && string.IsNullOrEmpty(requestedSerial)) primary = observations.FindIndex(o => o.ReadSuccess);
            var targetAvailable = primary >= 0;
            for (var index = 0; index < observations.Count; index++)
            {
                var observation = observations[index];
                if (!observation.ReadSuccess) continue;
                observation.PreservedBaseline = observation.State.Baseline.Clone();
                observation.PreserveBaseline = SyncPlanner.ShouldPreserveBaselineForManualRequest(true, targetAvailable, index == primary, true);
                if (!observation.PreserveBaseline) continue;
                observation.State.View.State = "Online";
                observation.State.View.Detail = targetAvailable ? "Read successfully; manual request scoped to another device" : "Requested device unavailable; changes left pending";
            }
            if (!targetAvailable) AddLog(string.IsNullOrEmpty(requestedSerial) ? "No online Android device is available for Copy to Windows." : "The selected Android device is not online.");
            else if (observations[primary].AndroidClip.HasContent) observations[primary].Action = SyncAction.PullAndroid;
        }
        else if (pushWindows)
        {
            foreach (var observation in observations)
                if (observation.ReadSuccess) observation.Action = windowsClip.HasContent ? SyncAction.PushWindows : SyncAction.None;
        }
        else
        {
            var windowsChanged = observations.Any(o => o.ReadSuccess && o.Changes.Windows);
            if (windowsChanged && !windowsClip.HasContent)
            {
                automaticHold = true;
                foreach (var observation in observations) if (observation.ReadSuccess) observation.Action = SyncAction.None;
            }
            else if (windowsChanged)
            {
                foreach (var observation in observations) if (observation.ReadSuccess) observation.Action = SyncAction.PushWindows;
            }
            else
            {
                var pullCandidates = observations.Select((o, i) => (o, i)).Where(x => x.o.ReadSuccess && x.o.Action == SyncAction.PullAndroid).Select(x => x.i).ToList();
                var conflictCandidates = new List<int>(pullCandidates);
                for (var i = 0; i < observations.Count; i++)
                    if (observations[i].ReadSuccess && observations[i].Changes.FirstSight && !conflictCandidates.Contains(i)) conflictCandidates.Add(i);
                var differentAndroidClips = conflictCandidates.Count > 1 && conflictCandidates.Skip(1).Any(i => !observations[conflictCandidates[0]].AndroidClip.SameAs(observations[i].AndroidClip));
                if (differentAndroidClips)
                {
                    conflict = true;
                    foreach (var index in conflictCandidates)
                    {
                        observations[index].Conflict = true;
                        observations[index].State.View.State = "Conflict";
                        observations[index].State.View.Detail = "Multiple Android clips changed; select one and choose Copy to Windows";
                    }
                    foreach (var observation in observations) observation.Action = SyncAction.None;
                    AddLogOnce("Multiple Android clipboard changes need a manual choice.");
                }
                else if (pullCandidates.Count > 0)
                {
                    primary = pullCandidates[0];
                    var source = observations[primary].AndroidClip;
                    for (var i = 0; i < observations.Count; i++)
                    {
                        if (i == primary || !observations[i].ReadSuccess) continue;
                        if (observations[i].AndroidClip.SameAs(source)) observations[i].Action = SyncAction.None;
                        else
                        {
                            observations[i].Action = SyncAction.PushWindows;
                            observations[i].Broadcast = true;
                        }
                    }
                }
            }
        }

        var windowsAfter = windowsClip.Clone();
        ClipboardClip? pulledClip = null;
        var pullAttempted = false;
        var pullDone = false;
        var primaryHandled = false;
        if (primary >= 0 && observations[primary].Action == SyncAction.PullAndroid)
        {
            pullAttempted = true;
            primaryHandled = true;
            var observation = observations[primary];
            var filtered = SyncPlanner.FilterForSettings(observation.AndroidClip, settings.SyncImages);
            if (!filtered.HasContent)
            {
                observation.State.View.State = "Online";
                observation.State.View.Detail = "Image sync is disabled; there is no text to copy";
                CommitBaseline(observation.State, windowsClip, observation.AndroidClip);
            }
            else if (_windows.TryWrite(filtered, out var windowsError))
            {
                var actualWindows = _windows.Read();
                windowsAfter = actualWindows.Success && actualWindows.Clip.HasContent ? actualWindows.Clip.Clone() : filtered;
                windowsClip = windowsAfter.Clone();
                pulledClip = windowsAfter.Clone();
                pullDone = true;
                observation.State.View.State = "Copied to Windows";
                observation.State.View.Detail = "Clipboard updated from Android";
                observation.State.Baseline.RetryAndroid = false;
                observation.State.Baseline.RetryWindows = false;
                CommitBaseline(observation.State, windowsAfter, observation.AndroidClip);
                AddLog($"Copied clipboard from {observation.Serial} to Windows.");
            }
            else
            {
                observation.State.View.State = "Clipboard error";
                observation.State.View.Detail = windowsError;
                CommitBaseline(observation.State, windowsClip, observation.AndroidClip);
                observation.State.Baseline.RetryAndroid = true;
                observation.State.Baseline.RetryWindows = false;
                AddLog(observation.Serial + ": " + windowsError);
            }
        }

        var pushSucceeded = false;
        for (var index = 0; index < observations.Count; index++)
        {
            var observation = observations[index];
            var state = observation.State;
            if (index == primary && primaryHandled) continue;
            if (!observation.ReadSuccess) continue;
            if (observation.PreserveBaseline)
            {
                state.Baseline.CopyFrom(observation.PreservedBaseline);
                continue;
            }
            if (conflict)
            {
                if (!observation.Conflict)
                {
                    state.View.State = "Online";
                    state.View.Detail = "Read successfully; another device needs a manual choice";
                    CommitBaseline(state, windowsAfter, observation.AndroidClip);
                }
                continue;
            }
            if (automaticHold)
            {
                state.View.State = "Online";
                state.View.Detail = "Windows clipboard is empty; automatic clearing is disabled";
                continue;
            }
            if (observation.Broadcast && pullAttempted && !pullDone)
            {
                observation.Broadcast = false;
                state.View.State = "Online";
                state.View.Detail = "Broadcast cancelled because Android copy failed";
                CommitBaseline(state, windowsAfter, observation.AndroidClip);
                continue;
            }
            if (observation.Action == SyncAction.PushWindows)
            {
                var source = pullDone && observation.Broadcast && pulledClip is not null ? pulledClip : windowsClip;
                var filtered = SyncPlanner.FilterForSettings(source, settings.SyncImages);
                if (!filtered.HasContent)
                {
                    state.View.State = "Online";
                    state.View.Detail = "Image sync is disabled; there is no text to copy";
                    CommitBaseline(state, windowsAfter, observation.AndroidClip);
                    continue;
                }
                var write = await _adb.WriteClipboardAsync(adb, observation.Serial, filtered, observation.InstallHelper);
                if (write.Success)
                {
                    var verified = await _adb.ReadClipboardAsync(adb, observation.Serial, installHelper: false);
                    var usable = verified.Success && verified.Clip.HasImage == filtered.HasImage
                        && (string.IsNullOrEmpty(filtered.TextUtf8) || (verified.Clip.HasText && verified.Clip.TextUtf8 == filtered.TextUtf8));
                    observation.AndroidClip = usable ? verified.Clip.Clone() : filtered.Clone();
                    state.View.State = "Synced to Android";
                    state.View.Detail = usable ? "Clipboard updated from Windows" : "Written; read-back will establish the new baseline";
                    state.Baseline.RetryAndroid = false;
                    state.Baseline.RetryWindows = false;
                    CommitBaseline(state, windowsAfter, observation.AndroidClip);
                    state.Baseline.SuppressNextAndroidChange = !usable;
                    pushSucceeded = true;
                }
                else
                {
                    state.View.State = "Sync error";
                    state.View.Detail = write.Error;
                    CommitBaseline(state, windowsAfter, observation.AndroidClip);
                    state.Baseline.RetryWindows = true;
                    state.Baseline.RetryAndroid = false;
                    AddLog(observation.Serial + ": " + write.Error);
                }
            }
            else
            {
                state.View.State = "Online";
                state.View.Detail = observation.AndroidClip.HasContent ? "Read successfully" : "Empty clipboard";
                CommitBaseline(state, windowsAfter, observation.AndroidClip);
            }
        }

        if (pullDone && pulledClip is not null && primary >= 0)
        {
            var source = await _adb.GetForegroundAppAsync(adb, observations[primary].Serial);
            NotificationRequested?.Invoke(NotificationText(pulledClip), source);
            if (pushSucceeded) AddLog("Synchronized the remaining Android devices.");
        }
        else if (pushSucceeded)
        {
            NotificationRequested?.Invoke(NotificationText(windowsClip), "Windows");
            AddLog("Copied clipboard from Windows to Android.");
        }
        UpdateWindowsPreview(windowsAfter);
        RefreshStatus();
    }

    private void UpdateDeviceList(IReadOnlyList<DeviceInfo> connected)
    {
        var connectedSerials = new HashSet<string>(connected.Select(d => d.Serial), StringComparer.Ordinal);
        foreach (var info in connected)
        {
            if (!_states.TryGetValue(info.Serial, out var state))
            {
                state = new DeviceState(new DeviceViewModel(info.Serial));
                _states.Add(info.Serial, state);
                Devices.Add(state.View);
            }
            state.View.Model = info.Model;
            state.WasBlocked = state.View.State == "Blocked / error";
            if (info.IsOnline)
            {
                state.View.State = "Reading";
                state.View.Detail = "Waiting for clipboard";
            }
            else
            {
                state.View.State = info.State;
                state.View.Detail = "Authorize USB debugging";
                if (info.State is "unauthorized" or "offline")
                    RequestUsbPrompt(info.Serial, $"{info.Serial}: USB debugging is unauthorized or offline. Enable USB debugging and authorize this computer on the phone.");
            }
        }
        foreach (var pair in _states)
        {
            if (connectedSerials.Contains(pair.Key)) continue;
            pair.Value.View.State = "Disconnected";
            pair.Value.View.Detail = "USB disconnected; synchronization baseline retained";
        }
        SelectedDevice ??= Devices.FirstOrDefault();
    }

    private static void CommitBaseline(DeviceState state, ClipboardClip windows, ClipboardClip android)
    {
        state.Baseline.Windows = windows.Clone();
        state.Baseline.Android = android.Clone();
        state.Baseline.HasWindows = true;
        state.Baseline.HasAndroid = true;
        state.Baseline.SuppressNextAndroidChange = false;
    }

    private void UpdateWindowsPreview(ClipboardClip clip)
    {
        _windowsClip = clip.Clone();
        WindowsText = clip.HasText ? clip.TextUtf8 : string.Empty;
        WindowsImageInfo = clip.HasImage ? $"Image ready  |  {clip.ImageBytes.Length} bytes" : "No image in clipboard";
        try { WindowsImage = clip.HasImage ? ImageCodec.Decode(clip.ImageBytes, clip.ImageEncoding) : null; }
        catch { WindowsImage = null; WindowsImageInfo = "Image preview unavailable"; }
    }

    private void SaveImage()
    {
        if (!_windowsClip.HasImage)
        {
            NotificationRequested?.Invoke("There is no image in the Windows clipboard.", "Clipboard");
            return;
        }
        var dialog = new SaveFileDialog { Filter = "PNG image (*.png)|*.png|All files (*.*)|*.*", FileName = "clipboard-image.png", DefaultExt = ".png" };
        if (dialog.ShowDialog() != true) return;
        try
        {
            var bytes = _windowsClip.ImageEncoding == ImageEncoding.Dib
                ? ImageCodec.EncodePng(ImageCodec.Decode(_windowsClip.ImageBytes, _windowsClip.ImageEncoding))
                : _windowsClip.ImageBytes;
            File.WriteAllBytes(dialog.FileName, bytes);
            NotificationRequested?.Invoke("Clipboard image saved as PNG.", "Clipboard");
        }
        catch (Exception ex) { NotificationRequested?.Invoke("Could not save the clipboard image as PNG: " + ex.Message, "Clipboard"); }
    }

    private void RequestUsbPrompt(string message) => RequestUsbPrompt(message, message);

    private void RequestUsbPrompt(string key, string message)
    {
        if (!_usbPrompted.Add(key)) return;
        UsbDebuggingRequested?.Invoke(message);
    }

    private void AddLogOnce(DeviceState state, string message)
    {
        var key = state.View.Serial + "|" + state.View.State + "|" + state.View.Detail;
        if (!_logKeys.Add(key)) return;
        AddLog(message);
    }

    private void AddLogOnce(string message)
    {
        if (_logKeys.Add(message)) AddLog(message);
    }

    private void AddLog(string message)
    {
        Logs.Add(new LogEntry(DateTime.Now.ToString("HH:mm:ss"), message));
        while (Logs.Count > 300) Logs.RemoveAt(0);
    }

    private static string NotificationText(ClipboardClip clip)
    {
        var text = clip.HasText && !string.IsNullOrEmpty(clip.TextUtf8) ? clip.TextUtf8 : clip.HasImage ? $"Image copied ({clip.ImageBytes.Length} bytes)" : "Clipboard is empty";
        if (clip.HasImage && clip.HasText && !string.IsNullOrEmpty(clip.TextUtf8)) text += "\n+ image";
        return text.Length > 240 ? text[..240] + "..." : text;
    }

    private void RefreshStatus()
    {
        var onlineCount = _states.Values.Count(s => s.View.State != "Disconnected" && s.View.State != "ADB unavailable");
        var suffix = !string.IsNullOrWhiteSpace(AdbError) ? AdbError : onlineCount == 0 ? "No online ADB devices" : $"{onlineCount} device(s)";
        StatusText = $"Monitoring: {(IsMonitoring ? "ON" : "OFF")}  |  {suffix}";
    }

    private bool SetProperty<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        OnPropertyChanged(name);
        return true;
    }

    private void OnPropertyChanged([CallerMemberName] string? name = null)
        => PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));
}
