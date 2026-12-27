namespace ALaMode;

/// <summary>Показывает подключение и позволяет исправить адрес без переустановки.</summary>
internal sealed class ServerPanel : Panel
{
    internal TextBox Address { get; } = new()
    {
        Text = "http://127.0.0.1:8080/api", MaxLength = 255,
        Font = new Font("Segoe UI", 13), BorderStyle = BorderStyle.FixedSingle
    };
    internal Button Connect { get; } = new()
    {
        Text = "Подключиться", BackColor = Color.FromArgb(25, 23, 25), ForeColor = Color.White,
        FlatStyle = FlatStyle.Flat, Font = new Font("Segoe UI", 11, FontStyle.Bold), Cursor = Cursors.Hand
    };
    internal Button Cancel { get; } = new()
    {
        Text = "Вернуться в гардероб", FlatStyle = FlatStyle.Flat, Visible = false,
        BackColor = Color.White, Cursor = Cursors.Hand
    };
    internal Label Status { get; } = new() { ForeColor = Color.FromArgb(156, 23, 76) };

    public ServerPanel()
    {
        Dock = DockStyle.Fill;
        Font = new Font("Segoe UI", 10);
        ForeColor = Color.FromArgb(25, 23, 25);
        var card = new Panel();
        Controls.Add(card);
        using var resource = typeof(ServerPanel).Assembly.GetManifestResourceStream("Brand")!;
        using var icon = new Icon(resource, 64, 64);
        var mark = new PictureBox
        {
            Image = icon.ToBitmap(),
            SizeMode = PictureBoxSizeMode.Zoom
        };
        var logo = new Label { Text = "À la Mode", Font = new Font("Georgia", 21, FontStyle.Bold | FontStyle.Italic) };
        var title = new Label { Text = "Где ваш гардероб?", Font = new Font("Segoe UI", 17, FontStyle.Bold) };
        var help = new Label { Text = "Если сервер на этом ПК, оставьте адрес как есть. Для другого компьютера замените IP и сохраните /api в конце." };
        var caption = new Label { Text = "Адрес API", Font = new Font("Segoe UI", 10, FontStyle.Bold) };
        var hint = new Label { Text = "Используйте HTTP только в доверенной сети.", ForeColor = Color.DimGray };
        Cancel.FlatAppearance.BorderSize = 0;
        card.Controls.AddRange([mark, logo, title, help, caption, Address, hint, Connect, Status, Cancel]);
        void Arrange()
        {
            int D(int n) => LogicalToDeviceUnits(n);
            int w = Math.Min(D(425), ClientSize.Width - D(44));
            int h = D(454);
            card.SetBounds((ClientSize.Width - w) / 2, Math.Max(0, (ClientSize.Height - h) / 2), w, h);
            mark.SetBounds(0, 0, D(46), D(46));
            logo.SetBounds(D(56), D(4), w - D(56), D(44));
            title.SetBounds(0, D(74), w, D(44));
            help.SetBounds(0, D(124), w, D(63));
            caption.SetBounds(0, D(193), w, D(23));
            Address.SetBounds(0, D(221), w, D(36));
            hint.SetBounds(0, D(260), w, D(40));
            Connect.SetBounds(0, D(304), w, D(48));
            Cancel.SetBounds(0, D(362), w, D(40));
            Status.SetBounds(0, D(408), w, D(46));
        }
        Resize += (_, _) => Arrange();
        DpiChangedAfterParent += (_, _) => Arrange();
        Arrange();
    }

    public void Busy(bool busy)
    {
        Connect.Enabled = Address.Enabled = Cancel.Enabled = !busy;
        Connect.Text = busy ? "Проверяем соединение…" : "Подключиться";
        if (busy) Status.Text = "";
    }
}
