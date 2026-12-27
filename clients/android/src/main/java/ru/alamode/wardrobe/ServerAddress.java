package ru.alamode.wardrobe;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Проверяет адрес API гардероба. Незащищённое подключение оставлено для домашней сети. */
final class ServerAddress {
    private static final String API_PATH = "/api";
    private static final Pattern LOCAL = Pattern.compile(
        "(?:10\\.\\d{1,3}|192\\.168|172\\.(?:1[6-9]|2\\d|3[01]))\\.\\d{1,3}\\.\\d{1,3}");

    private ServerAddress() {}

    static URI parse(String input) {
        String text = input.trim();
        URI uri = URI.create(text.contains("://") ? text : "http://" + text);
        String host = uri.getHost();
        if (host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || !isApiPath(uri.getRawPath())
                || uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new IllegalArgumentException();
        }
        host = host.toLowerCase(Locale.ROOT);
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        boolean local = LOCAL.matcher(host).matches() || host.equals("lika.mistress")
                || host.endsWith(".local") || host.endsWith(".lan");
        if (!scheme.equals("https") && !(scheme.equals("http") && local)) {
            throw new IllegalArgumentException();
        }
        return URI.create(scheme + "://" + host
                + (uri.getPort() == -1 ? "" : ":" + uri.getPort()) + API_PATH);
    }

    private static boolean isApiPath(String path) {
        return API_PATH.equals(path) || (API_PATH + "/").equals(path);
    }

    static URI session(URI api) {
        return URI.create(api + "/auth/session");
    }

    static boolean isCollage(URI api, String url) {
        return matches(api, url) && (api.getPath() + "/collages").equals(URI.create(url).getRawPath());
    }

    static boolean matches(URI origin, String value) {
        if (origin == null || value == null) return false;
        try {
            URI url = URI.create(value);
            return origin.getScheme().equalsIgnoreCase(url.getScheme())
                    && origin.getHost().equalsIgnoreCase(url.getHost())
                    && port(origin) == port(url) && url.getRawUserInfo() == null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static int port(URI uri) {
        if (uri.getPort() >= 0) return uri.getPort();
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }
}
