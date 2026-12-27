package ru.alamode.wardrobe;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.net.URI;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Отдельный профиль WebView и настройки адреса личного сервера. */
public final class MainActivity extends Activity {
    private static final String SERVER = "server";
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private WebView site;
    private WardrobeBrowser browser;
    private EditText address;
    private TextView status;
    private Button submit;
    private View settings;
    private Button change;
    private View toolbar;
    private View cancel;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        site = findViewById(R.id.site);
        settings = findViewById(R.id.settings);
        status = findViewById(R.id.status);
        toolbar = findViewById(R.id.toolbar);
        change = findViewById(R.id.server);
        cancel = findViewById(R.id.cancel);
        address = findViewById(R.id.address);
        submit = findViewById(R.id.connect);
        browser = new WardrobeBrowser(this, site, io);
        change.setOnClickListener(v -> showSettings(false));
        cancel.setOnClickListener(v -> showSite());
        findViewById(R.id.reload).setOnClickListener(v -> site.reload());
        submit.setOnClickListener(v -> connect());
        address.setOnEditorActionListener((v, action, event) -> {
            connect();
            return true;
        });
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        String saved = getPreferences(MODE_PRIVATE).getString(SERVER, "");
        if (!saved.isEmpty()) {
            address.setText(saved);
            connect();
        }
    }

    private void connect() {
        if (!submit.isEnabled()) return;
        URI next;
        try {
            next = ServerAddress.parse(address.getText().toString());
        } catch (IllegalArgumentException ex) {
            status.setText(R.string.invalid);
            return;
        }
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(address.getWindowToken(), 0);
        busy(true);
        io.execute(() -> {
            boolean available = WardrobeHttp.available(next);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy(false);
                if (!available) {
                    status.setText(R.string.offline);
                    return;
                }
                address.setText(next.toString());
                change.setText(getString(R.string.change, next.getAuthority() + next.getPath()));
                showSite();
                browser.open(next);
            });
        });
    }

    private void busy(boolean busy) {
        submit.setEnabled(!busy);
        address.setEnabled(!busy);
        cancel.setEnabled(!busy);
        submit.setText(busy ? R.string.busy : R.string.connect);
        status.setText("");
    }

    void loaded(URI server) {
        getPreferences(MODE_PRIVATE).edit().putString(SERVER, server.toString()).apply();
    }

    void showSettings(boolean failed) {
        site.setVisibility(View.GONE);
        toolbar.setVisibility(View.GONE);
        settings.setVisibility(View.VISIBLE);
        cancel.setVisibility(failed ? View.GONE : View.VISIBLE);
        status.setText(failed ? getString(R.string.offline) : "");
    }

    private void showSite() {
        settings.setVisibility(View.GONE);
        toolbar.setVisibility(View.VISIBLE);
        site.setVisibility(View.VISIBLE);
        site.requestFocus();
    }

    private void goBack() {
        if (settings.isShown() && cancel.isShown() && cancel.isEnabled()) showSite();
        else if (site.isShown() && site.canGoBack()) site.goBack();
        else moveTaskToBack(true);
    }

    // Только Android 8–12. С API 33 жесты обрабатывает OnBackInvokedDispatcher в onCreate.
    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { goBack(); }

    @Override
    public void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        browser.result(request, code == RESULT_OK, data);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        browser.permission(code);
    }

    @Override
    public void onDestroy() {
        io.shutdownNow();
        browser.close();
        site.destroy();
        super.onDestroy();
    }
}
