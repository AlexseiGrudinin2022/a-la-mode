package ru.alamode.wardrobe;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import org.json.JSONException;
import org.json.JSONObject;

/** Проверка доступности и получение коллажа с того же сервера без переходов на другие адреса. */
final class WardrobeHttp {
    private static final int TIMEOUT_MS = 9000;
    private static final int SESSION_LIMIT = 32768;

    private WardrobeHttp() {}

    static boolean available(URI origin) {
        try {
            var bytes = new ByteArrayOutputStream();
            fetch(origin.resolve("/api/v1/auth/session"), null, bytes, SESSION_LIMIT, "application/json");
            var data = new JSONObject(bytes.toString("UTF-8"));
            return data.has("account") && data.has("registration") && data.has("csrf");
        } catch (IOException | JSONException ex) {
            return false;
        }
    }

    static void collage(URI source, String cookie, OutputStream output) throws IOException {
        fetch(source, cookie, output, 16 * 1024 * 1024, "image/png");
    }

    private static void fetch(URI url, String cookie, OutputStream out, int limit, String type)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) url.toURL().openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setUseCaches(false);
            if (cookie != null) conn.setRequestProperty("Cookie", cookie);
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK || conn.getContentType() == null
                    || !conn.getContentType().startsWith(type)) throw new IOException();
            try (InputStream input = conn.getInputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    limit -= count;
                    if (limit < 0) throw new IOException();
                    out.write(buffer, 0, count);
                }
            }
        } finally {
            conn.disconnect();
        }
    }
}
