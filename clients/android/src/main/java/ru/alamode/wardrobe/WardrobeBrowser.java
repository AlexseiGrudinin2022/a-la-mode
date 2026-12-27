package ru.alamode.wardrobe;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.util.concurrent.ExecutorService;

/** Открывает гардероб, управляет разрешениями и сохраняет коллаж через системный диалог. */
final class WardrobeBrowser extends WebChromeClient {
    private static final int SAVE = 42;
    private static final int LOCATION = 43;
    private final MainActivity host;
    private final WebView site;
    private final ExecutorService io;
    private final PhotoChooser chooser;
    private URI origin;
    private URI download;
    private String location;
    private GeolocationPermissions.Callback permission;
    private boolean clearHistory;

    WardrobeBrowser(MainActivity host, WebView site, ExecutorService io) {
        this.host = host;
        this.site = site;
        this.io = io;
        chooser = new PhotoChooser(host);
        chooser.clearCache();
        WebSettings settings = site.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(site, false);
        site.setWebChromeClient(this);
        site.setWebViewClient(new Navigation());
        site.setDownloadListener((url, agent, disposition, mime, size) -> save(url));
    }

    void open(URI next) {
        origin = next;
        clearHistory = true;
        site.loadUrl(next + "/");
    }

    private final class Navigation extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri url = request.getUrl();
            if (ServerAddress.matches(origin, url.toString())) return false;
            if (request.isForMainFrame() && request.hasGesture() && "https".equals(url.getScheme())) {
                try {
                    host.startActivity(new Intent(Intent.ACTION_VIEW, url));
                } catch (RuntimeException ex) {
                    toast(R.string.no_app);
                }
            }
            return true;
        }

        @Override public void onPageFinished(WebView view, String url) {
            if (clearHistory && ServerAddress.matches(origin, url) && site.isShown()) {
                site.clearHistory();
                clearHistory = false;
                host.loaded(origin);
            }
        }

        @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) host.showSettings(true);
        }

        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                android.webkit.WebResourceResponse response) {
            if (request.isForMainFrame()) host.showSettings(true);
        }
    }

    @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> receiver, FileChooserParams params) {
        if (!ServerAddress.matches(origin, view.getUrl())) return false;
        chooser.choose(receiver, params);
        return true;
    }

    @Override public void onGeolocationPermissionsShowPrompt(String source, GeolocationPermissions.Callback cb) {
        if (!ServerAddress.matches(origin, source) || !"https".equals(origin.getScheme())) {
            cb.invoke(source, false, false);
            return;
        }
        if (permission != null) permission.invoke(location, false, false);
        permission = cb;
        location = source;
        if (canLocate()) permission(LOCATION);
        else host.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION);
    }

    private boolean canLocate() {
        return host.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    void permission(int code) {
        if (code != LOCATION || permission == null) return;
        permission.invoke(location, canLocate() && ServerAddress.matches(origin, location), false);
        permission = null;
    }

    private void save(String url) {
        if (!ServerAddress.matches(origin, url) || download != null) return;
        URI source = URI.create(url);
        if (!"/api/v1/collages".equals(source.getPath())) return;
        download = source;
        try {
            host.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/png")
                    .putExtra(Intent.EXTRA_TITLE, "a-la-mode.png"), SAVE);
        } catch (RuntimeException ex) {
            download = null;
            toast(R.string.failed);
        }
    }

    void result(int request, boolean success, Intent data) {
        if (request == PhotoChooser.REQUEST) chooser.result(success, data);
        if (request != SAVE || download == null) return;
        URI source = download;
        download = null;
        if (!success || data == null || data.getData() == null) return;
        Uri file = data.getData();
        if (!"content".equals(file.getScheme())) return;
        String cookie = CookieManager.getInstance().getCookie(source.toString());
        io.execute(() -> {
            try (OutputStream out = host.getContentResolver().openOutputStream(file)) {
                if (out == null) throw new IOException();
                WardrobeHttp.collage(source, cookie, out);
            } catch (IOException | RuntimeException ex) {
                toast(R.string.failed);
                return;
            }
            toast(R.string.downloaded);
        });
    }

    private void toast(int message) {
        host.runOnUiThread(() -> Toast.makeText(host, message, Toast.LENGTH_LONG).show());
    }

    void close() {
        chooser.cancel();
        chooser.clearCache();
        if (permission != null) permission.invoke(location, false, false);
    }
}
