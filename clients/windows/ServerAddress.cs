using System.Net;
using System.Text.Json;

namespace ALaMode;

/// <summary>Проверяет адрес и ответ Spring до открытия формы входа.</summary>
internal static class ServerAddress
{
    private const string ApiPath = "/api";
    private static readonly HttpClient Client = new(new HttpClientHandler
    {
        AllowAutoRedirect = false,
        UseCookies = false
    }) { Timeout = TimeSpan.FromSeconds(9), MaxResponseContentBufferSize = 32768 };

    public static Uri Parse(string input)
    {
        string address = input.Trim();
        if (!address.Contains("://")) address = "http://" + address;
        if (address.Contains('\\') || !Uri.TryCreate(address, UriKind.Absolute, out var url)
            || url.Scheme is not ("http" or "https") || url.Port is < 1 or > 65535
            || url.UserInfo != "" || url.Query != "" || url.Fragment != ""
            || !HasApiPath(address))
            throw new FormatException("Укажите адрес API, например http://192.168.1.10:8080/api");
        if (url.Scheme == "http" && !IsLocal(url))
            throw new FormatException("Для внешнего сервера укажите адрес с https://");
        return new Uri(url, ApiPath);
    }

    private static bool HasApiPath(string address)
    {
        // Проверяем введённый путь до нормализации сегментов и экранирования в Uri.
        int index = address.IndexOf('/', address.IndexOf("://", StringComparison.Ordinal) + 3);
        if (index < 0) return false;
        string path = address[index..];
        return path == ApiPath || path == ApiPath + "/";
    }

    private static bool IsLocal(Uri uri)
    {
        if (uri.IsLoopback || uri.Host == "lika.mistress" ||
            uri.Host.EndsWith(".local", StringComparison.OrdinalIgnoreCase) ||
            uri.Host.EndsWith(".lan", StringComparison.OrdinalIgnoreCase)) return true;
        if (!IPAddress.TryParse(uri.Host, out var ip)) return false;
        return ip.GetAddressBytes() is [10, _, _, _] or [192, 168, _, _] or [172, >= 16 and <= 31, _, _];
    }

    public static async Task VerifyAsync(Uri server, CancellationToken stop)
    {
        using var response = await Client.GetAsync(new Uri(server.AbsoluteUri + "/auth/session"), stop);
        response.EnsureSuccessStatusCode();
        using var data = JsonDocument.Parse(await response.Content.ReadAsByteArrayAsync(stop));
        var root = data.RootElement;
        if (root.ValueKind != JsonValueKind.Object || !root.TryGetProperty("account", out _) ||
            !root.TryGetProperty("registration", out _) || !root.TryGetProperty("csrf", out _))
            throw new JsonException();
    }

    public static bool Matches(Uri server, string address) =>
        Uri.TryCreate(address, UriKind.Absolute, out var uri) && uri.Scheme == server.Scheme &&
        uri.IdnHost == server.IdnHost && uri.Port == server.Port && uri.UserInfo == "";
}
