using System.Text.Json;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

namespace ALaMode;

/// <summary>Окно приложения. Сохраняет только адрес сервера в профиле Windows.</summary>
internal sealed class WardrobeWindow : Form
{
    private readonly string serverFile;
    private readonly CancellationTokenSource stop = new();
    private readonly ServerPanel settings = new();
    private readonly ToolStrip toolbar = new()
    {
        GripStyle = ToolStripGripStyle.Hidden, Visible = false, Dock = DockStyle.Top,
        BackColor = Color.White, Padding = new Padding(12, 6, 12, 6), RenderMode = ToolStripRenderMode.System
    };
    private readonly ToolStripLabel site = new();
    private readonly ToolStripButton back = new("Назад") { Visible = false };
    private readonly WebView2 browser = new()
    {
        Dock = DockStyle.Fill, Visible = false
    };
    private Uri? server;

    public WardrobeWindow(string? directory = null)
    {
        directory ??= Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "ALaMode");
        serverFile = Path.Combine(directory, "server.txt");
        browser.CreationProperties = new CoreWebView2CreationProperties
        {
            UserDataFolder = Path.Combine(directory, "WebView")
        };
        Text = "À la Mode";
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        StartPosition = FormStartPosition.CenterScreen;
        MinimumSize = new Size(480, 560);
        Size = new Size(1260, 900);
        BackColor = Color.White;
        Controls.AddRange([browser, settings, toolbar]);
        toolbar.Items.Add(back);
        toolbar.Items.Add(site);
        toolbar.Items.Add(new ToolStripButton("Сменить сервер", null, (_, _) => ShowSettings())
            { Alignment = ToolStripItemAlignment.Right });
        toolbar.Items.Add(new ToolStripButton("Обновить", null, (_, _) => browser.Reload())
            { Alignment = ToolStripItemAlignment.Right });
        back.Click += (_, _) => { if (browser.CanGoBack) browser.GoBack(); };
        settings.Connect.Click += async (_, _) => await ConnectAsync();
        settings.Cancel.Click += (_, _) => ShowBrowser();
        AcceptButton = settings.Connect;
        Shown += async (_, _) =>
        {
            if (!File.Exists(serverFile)) return;
            try { settings.Address.Text = File.ReadAllText(serverFile); }
            catch (Exception ex) when (ex is IOException or UnauthorizedAccessException) { return; }
            await ConnectAsync();
        };
        FormClosed += (_, _) => stop.Cancel();
    }

    private async Task ConnectAsync()
    {
        if (!settings.Connect.Enabled) return;
        settings.Busy(true);
        try
        {
            var next = ServerAddress.Parse(settings.Address.Text);
            await ServerAddress.VerifyAsync(next, stop.Token);
            if (stop.IsCancellationRequested) return;
            Directory.CreateDirectory(Path.GetDirectoryName(serverFile)!);
            if (browser.CoreWebView2 == null)
            {
                await browser.EnsureCoreWebView2Async();
                if (stop.IsCancellationRequested) return;
                BrowserPolicy.Configure(browser.CoreWebView2!, () => server,
                    () => back.Visible = browser.CanGoBack,
                    () => ShowSettings("Не удалось загрузить гардероб. Проверьте соединение и попробуйте ещё раз."));
            }
            var url = next.GetLeftPart(UriPartial.Authority);
            File.WriteAllText(serverFile, url);
            settings.Address.Text = url;
            site.Text = url;
            server = next;
            ShowBrowser();
            browser.CoreWebView2!.Navigate(next.AbsoluteUri);
        }
        catch (Exception) when (stop.IsCancellationRequested) { }
        catch (WebView2RuntimeNotFoundException)
        {
            ShowSettings("Для запуска нужен Microsoft Edge WebView2 Runtime.");
            if (MessageBox.Show(this, "Открыть страницу загрузки WebView2 на сайте Microsoft?",
                Text, MessageBoxButtons.YesNo) == DialogResult.Yes)
                BrowserPolicy.OpenExternal("https://developer.microsoft.com/microsoft-edge/webview2/");
        }
        catch (FormatException error) { ShowSettings(error.Message); }
        catch (JsonException) { ShowSettings("По этому адресу нет сервера À la Mode. Проверьте адрес и порт."); }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException)
        {
            ShowSettings("Сервер не отвечает. Проверьте адрес, сеть и запуск À la Mode на компьютере.");
        }
        catch (Exception) { ShowSettings("Проверьте доступ к профилю Windows и WebView2."); }
        finally { if (!IsDisposed) settings.Busy(false); }
    }

    private void ShowSettings(string error = "")
    {
        settings.Cancel.Visible = server != null && error.Length == 0;
        toolbar.Visible = browser.Visible = false;
        settings.Status.Text = error;
        settings.Visible = true;
        AcceptButton = settings.Connect;
        settings.Address.Focus();
    }

    private void ShowBrowser()
    {
        AcceptButton = null;
        settings.Visible = false;
        toolbar.Visible = browser.Visible = true;
        browser.Focus();
    }
}
