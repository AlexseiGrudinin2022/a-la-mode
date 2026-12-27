using ALaMode;
using Microsoft.Web.WebView2.WinForms;

internal static class Program
{
    [STAThread]
    static int Main(string[] args)
    {
        foreach (var address in new[] { "https://a.com/a", "file:///a", "example.org", "https://a:b@host/" })
        {
            try { ServerAddress.Parse(address); return 1; }
            catch (FormatException) { }
        }
        var server = ServerAddress.Parse("192.168.1.10:8080");
        if (!ServerAddress.Matches(server, "http://192.168.1.10:8080/api/v1") ||
            ServerAddress.Matches(server, "http://192.168.1.10:80/") ||
            ServerAddress.Matches(server, "https://192.168.1.10:8080/")) return 1;
        Console.WriteLine("OK server addresses and navigation");
        if (args.Length != 1) return 0;

        Application.SetHighDpiMode(HighDpiMode.PerMonitorV2);
        Application.EnableVisualStyles();
        var profile = Path.Combine(args[0], "qa-" + Guid.NewGuid().ToString("N"));
        using var form = new WardrobeWindow(profile) { ShowInTaskbar = false, Opacity = 0 };
        var settings = form.Controls.OfType<ServerPanel>().Single();
        var web = form.Controls.OfType<WebView2>().Single();
        bool passed = false;
        form.Shown += async (_, _) =>
        {
            await Task.Delay(400);
            using (var picture = new Bitmap(form.Width, form.Height))
            {
                form.DrawToBitmap(picture, new Rectangle(0, 0, form.Width, form.Height));
                picture.Save(Path.Combine(args[0], "connection.png"), System.Drawing.Imaging.ImageFormat.Png);
            }
            settings.Address.Text = "http://127.0.0.1:18080";
            settings.Connect.PerformClick();
            for (int i = 0; i < 80; i++)
            {
                await Task.Delay(300);
                if (settings.Status.Text.Length > 0) { Console.WriteLine(settings.Status.Text); break; }
                if (!web.Visible || web.CoreWebView2 == null) continue;
                var loaded = await web.ExecuteScriptAsync("!!document.querySelector('input[name=login]')");
                if (loaded != "true") continue;
                Console.WriteLine("OK React login via WebView2");
                passed = File.ReadAllText(Path.Combine(profile, "server.txt")) == "http://127.0.0.1:18080";
                break;
            }
            form.Close();
        };
        Application.Run(form);
        return passed ? 0 : 1;
    }
}
