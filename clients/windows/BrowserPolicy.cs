using System.Diagnostics;
using Microsoft.Web.WebView2.Core;

namespace ALaMode;

/// <summary>Оставляет в окне только гардероб. Ссылки на товары открываются в браузере.</summary>
internal static class BrowserPolicy
{
    internal static void Configure(CoreWebView2 core, Func<Uri?> current, Action ready, Action failed)
    {
        bool Allowed(string address) => current() is Uri origin && ServerAddress.Matches(origin, address);
        core.Settings.UserAgent += " ALaMode/Windows";
        core.Settings.AreHostObjectsAllowed = false;
        core.Settings.IsWebMessageEnabled = false;
        core.Settings.IsStatusBarEnabled = false;
        core.Settings.AreDevToolsEnabled = false;
        core.Settings.IsPasswordAutosaveEnabled = false;
        core.NavigationStarting += (_, e) => { if (!Allowed(e.Uri)) e.Cancel = true; };
        core.NavigationCompleted += (_, e) =>
        {
            if (!e.IsSuccess && e.WebErrorStatus != CoreWebView2WebErrorStatus.OperationCanceled) failed();
            else ready();
        };
        core.NewWindowRequested += (_, e) =>
        {
            e.Handled = true;
            if (!e.IsUserInitiated) return;
            if (Allowed(e.Uri)) core.Navigate(e.Uri);
            else OpenExternal(e.Uri);
        };
        core.PermissionRequested += (_, e) =>
        {
            if (!Allowed(e.Uri) || e.PermissionKind is not
                (CoreWebView2PermissionKind.Camera or CoreWebView2PermissionKind.Geolocation))
                e.State = CoreWebView2PermissionState.Deny;
        };
        core.DownloadStarting += (_, e) => { if (!Allowed(e.DownloadOperation.Uri)) e.Cancel = true; };
    }

    internal static void OpenExternal(string address)
    {
        if (!Uri.TryCreate(address, UriKind.Absolute, out var url) || url.Scheme != "https" || url.UserInfo != "")
            return;
        try { Process.Start(new ProcessStartInfo(url.AbsoluteUri) { UseShellExecute = true }); }
        catch (System.ComponentModel.Win32Exception) { MessageBox.Show("Не удалось открыть браузер.", "À la Mode"); }
    }
}
