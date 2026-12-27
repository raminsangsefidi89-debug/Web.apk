using System.ComponentModel;
using System.Windows;
using System.Windows.Interop;
using ADBClipboardSync.Models;
using ADBClipboardSync.Services;
using ADBClipboardSync.ViewModels;
using Microsoft.Win32;

namespace ADBClipboardSync;

public partial class MainWindow : Window
{
    private readonly MainViewModel _viewModel;
    private TrayService? _tray;
    private NotificationWindow? _notification;
    private bool _exitRequested;

    public MainWindow()
    {
        InitializeComponent();
        _viewModel = new MainViewModel();
        DataContext = _viewModel;
        _viewModel.NotificationRequested += ShowNotification;
        _viewModel.UsbDebuggingRequested += ShowUsbPrompt;
        try { _tray = new TrayService(ShowFromTray, RequestExit); }
        catch { /* The main window still works if tray registration is unavailable. */ }
        Loaded += (_, _) => _viewModel.Initialize();
        Closing += OnClosing;
        Closed += (_, _) => { _viewModel.Dispose(); _tray?.Dispose(); };
    }

    protected override void OnSourceInitialized(EventArgs e)
    {
        base.OnSourceInitialized(e);
        if (PresentationSource.FromVisual(this) is HwndSource source) source.AddHook(WindowProc);
    }

    private IntPtr WindowProc(IntPtr hwnd, int message, IntPtr wParam, IntPtr lParam, ref bool handled)
    {
        // NSIS uses this explicit message for upgrades because WM_CLOSE means
        // hide-to-tray in the redesigned application.
        if (message == 32773)
        {
            handled = true;
            RequestExit();
        }
        return IntPtr.Zero;
    }

    private void OnClosing(object? sender, CancelEventArgs e)
    {
        if (_exitRequested) return;
        if (_tray is null)
        {
            _exitRequested = true;
            _viewModel.Dispose();
            if (Application.Current is not null) Application.Current.Shutdown();
            return;
        }
        e.Cancel = true;
        Hide();
    }

    private void ShowFromTray()
    {
        if (!IsVisible) Show();
        if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
        Activate();
    }

    private void RequestExit()
    {
        _exitRequested = true;
        _viewModel.Dispose();
        _tray?.Dispose();
        if (Application.Current is not null) Application.Current.Shutdown();
    }

    private void ShowNotification(string text, string source)
    {
        _notification?.Close();
        _notification = new NotificationWindow(source, text);
        _notification.Show();
    }

    private void ShowUsbPrompt(string message)
    {
        MessageBox.Show(this, message, "USB debugging", MessageBoxButton.OK, MessageBoxImage.Information);
    }

    private void SettingsTab_Loaded(object sender, RoutedEventArgs e) => LoadSettingsControls();

    private void LoadSettingsControls()
    {
        var settings = _viewModel.Settings;
        AdbPathTextBox.Text = settings.AdbPath;
        IntervalTextBox.Text = settings.IntervalMs.ToString();
        AutoStartCheckBox.IsChecked = settings.AutoStart;
        InstallHelperCheckBox.IsChecked = settings.InstallHelper;
        SyncImagesCheckBox.IsChecked = settings.SyncImages;
    }

    private void BrowseAdb_Click(object sender, RoutedEventArgs e)
    {
        var dialog = new OpenFileDialog
        {
            Title = "Select adb.exe",
            Filter = "ADB executable (adb.exe)|adb.exe|All files (*.*)|*.*",
            CheckFileExists = true,
            FileName = AdbPathTextBox.Text,
        };
        if (dialog.ShowDialog(this) == true) AdbPathTextBox.Text = dialog.FileName;
    }

    private void SaveSettings_Click(object sender, RoutedEventArgs e)
    {
        if (!int.TryParse(IntervalTextBox.Text.Trim(), out var interval) || interval is < 500 or > 30000)
        {
            MessageBox.Show(this, "Enter a polling interval from 500 to 30000 milliseconds.", "Settings", MessageBoxButton.OK, MessageBoxImage.Warning);
            return;
        }
        var settings = new AppSettings
        {
            AdbPath = AdbPathTextBox.Text.Trim(),
            IntervalMs = interval,
            AutoStart = AutoStartCheckBox.IsChecked == true,
            InstallHelper = InstallHelperCheckBox.IsChecked == true,
            SyncImages = SyncImagesCheckBox.IsChecked == true,
        };
        try
        {
            _viewModel.ApplySettings(settings);
            MessageBox.Show(this, "Settings saved. USB synchronization will use these values.", "Settings", MessageBoxButton.OK, MessageBoxImage.Information);
        }
        catch (Exception ex)
        {
            MessageBox.Show(this, ex.Message, "Settings", MessageBoxButton.OK, MessageBoxImage.Error);
        }
    }

    private void ResetSettings_Click(object sender, RoutedEventArgs e)
    {
        AdbPathTextBox.Text = string.Empty;
        IntervalTextBox.Text = "2000";
        AutoStartCheckBox.IsChecked = false;
        InstallHelperCheckBox.IsChecked = true;
        SyncImagesCheckBox.IsChecked = true;
        SaveSettings_Click(sender, e);
    }

    private void About_Click(object sender, RoutedEventArgs e)
    {
        var about = new AboutWindow { Owner = this };
        about.ShowDialog();
    }
}
