using System.Windows;
using System.Windows.Media.Animation;
using System.Windows.Threading;

namespace ADBClipboardSync;

public partial class NotificationWindow : Window
{
    private DispatcherTimer? _timer;
    private bool _closing;

    public NotificationWindow(string source, string text)
    {
        InitializeComponent();
        SourceText.Text = source;
        BodyText.Text = text;
        Loaded += OnLoaded;
    }

    private void OnLoaded(object sender, RoutedEventArgs e)
    {
        var area = SystemParameters.WorkArea;
        Left = area.Right - Width - 20;
        Top = area.Bottom - 190;
        Opacity = 0;
        var fadeIn = new DoubleAnimation(1, new Duration(TimeSpan.FromMilliseconds(180)));
        BeginAnimation(OpacityProperty, fadeIn);
        _timer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(6) };
        _timer.Tick += (_, _) => HideNotification();
        _timer.Start();
    }

    private void Close_Click(object sender, RoutedEventArgs e) => HideNotification();

    private void HideNotification()
    {
        if (_closing) return;
        _closing = true;
        _timer?.Stop();
        var fadeOut = new DoubleAnimation(0, new Duration(TimeSpan.FromMilliseconds(180)));
        fadeOut.Completed += (_, _) => Close();
        BeginAnimation(OpacityProperty, fadeOut);
    }

    protected override void OnClosed(EventArgs e)
    {
        _timer?.Stop();
        base.OnClosed(e);
    }
}
