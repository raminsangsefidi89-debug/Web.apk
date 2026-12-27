using System.ComponentModel;
using System.Runtime.CompilerServices;

namespace ADBClipboardSync.ViewModels;

public sealed class DeviceViewModel : INotifyPropertyChanged
{
    private string _state = "Waiting";
    private string _detail = string.Empty;
    private string _lastClip = "No clipboard observation";
    private string _model = string.Empty;
    private int _sdk;

    public DeviceViewModel(string serial) => Serial = serial;

    public string Serial { get; }
    public string Title => string.IsNullOrEmpty(Model) ? Serial : $"{Model}  ·  {Serial}";
    public string Model
    {
        get => _model;
        set
        {
            if (SetProperty(ref _model, value)) PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(Title)));
        }
    }
    public string State { get => _state; set => SetProperty(ref _state, value); }
    public string Detail { get => _detail; set => SetProperty(ref _detail, value); }
    public string LastClip { get => _lastClip; set => SetProperty(ref _lastClip, value); }
    public int Sdk { get => _sdk; set => SetProperty(ref _sdk, value); }
    public bool IsOnline => State == "Online" || State == "Reading" || State == "Synced to Android" || State == "Copied to Windows";
    public bool IsConflict => State == "Conflict";

    public event PropertyChangedEventHandler? PropertyChanged;

    private bool SetProperty<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value)) return false;
        field = value;
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));
        if (name == nameof(State))
        {
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(IsOnline)));
            PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(IsConflict)));
        }
        return true;
    }
}

public sealed record LogEntry(string Time, string Message);
