using System.Drawing;
using System.Windows.Forms;

namespace ADBClipboardSync.Services;

public sealed class TrayService : IDisposable
{
    private readonly NotifyIcon _icon;
    private readonly ContextMenuStrip _menu;
    private readonly Icon? _ownedIcon;

    public TrayService(Action openRequested, Action exitRequested)
    {
        _menu = new ContextMenuStrip();
        _menu.Items.Add(new ToolStripMenuItem("Open ADB Clipboard Sync", null, (_, _) => openRequested()));
        _menu.Items.Add(new ToolStripSeparator());
        _menu.Items.Add(new ToolStripMenuItem("Exit", null, (_, _) => exitRequested()));
        _icon = new NotifyIcon
        {
            Text = "ADB Clipboard Sync",
            ContextMenuStrip = _menu,
            Visible = true,
        };
        var iconPath = Path.Combine(AppContext.BaseDirectory, "assets", "app-icon.ico");
        if (!File.Exists(iconPath)) iconPath = Path.Combine(AppContext.BaseDirectory, "app-icon.ico");
        if (File.Exists(iconPath))
        {
            _ownedIcon = new Icon(iconPath);
            _icon.Icon = _ownedIcon;
        }
        else _icon.Icon = SystemIcons.Application;
        _icon.DoubleClick += (_, _) => openRequested();
    }

    public void ShowNotification(string title, string message)
    {
        _icon.ShowBalloonTip(3000, title, message, ToolTipIcon.Info);
    }

    public void Dispose()
    {
        _icon.Visible = false;
        _icon.Dispose();
        _menu.Dispose();
        _ownedIcon?.Dispose();
    }
}
