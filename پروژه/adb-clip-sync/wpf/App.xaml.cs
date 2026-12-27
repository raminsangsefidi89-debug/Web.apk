using System.Windows;

namespace ADBClipboardSync;

public partial class App : Application
{
    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);
        var window = new MainWindow();
        this.MainWindow = window;
        window.Show();
    }
}
