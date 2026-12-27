using System.Diagnostics;
using System.Windows;

namespace ADBClipboardSync;

public partial class AboutWindow : Window
{
    private const string RepositoryUrl = "https://github.com/raminsangsefidi89-debug/Web.apk";

    public AboutWindow() => InitializeComponent();

    private void Repository_Click(object sender, RoutedEventArgs e)
    {
        try { Process.Start(new ProcessStartInfo { FileName = RepositoryUrl, UseShellExecute = true }); }
        catch (Exception ex) { MessageBox.Show(this, ex.Message, "About", MessageBoxButton.OK, MessageBoxImage.Warning); }
    }

    private void Close_Click(object sender, RoutedEventArgs e) => Close();
}
