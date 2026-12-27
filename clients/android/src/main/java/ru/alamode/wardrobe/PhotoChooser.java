package ru.alamode.wardrobe;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient.FileChooserParams;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.IOException;

/** Передаёт странице один выбранный снимок или результат системной камеры. */
final class PhotoChooser {
    static final int REQUEST = 41;
    private final Activity host;
    private ValueCallback<Uri[]> receiver;
    private Uri capture;

    PhotoChooser(Activity host) {
        this.host = host;
    }

    void choose(ValueCallback<Uri[]> next, FileChooserParams params) {
        cancel();
        receiver = next;
        try {
            Intent intent;
            if (params.isCaptureEnabled()) {
                File dir = new File(host.getCacheDir(), "camera");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                File file = File.createTempFile("photo-", ".jpg", dir);
                capture = FileProvider.getUriForFile(host, host.getPackageName() + ".photos", file);
                intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                        .putExtra(MediaStore.EXTRA_OUTPUT, capture)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                intent.setClipData(ClipData.newRawUri("photo", capture));
            } else {
                intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
            }
            host.startActivityForResult(intent, REQUEST);
        } catch (IOException | RuntimeException ex) {
            cancel();
            Toast.makeText(host, R.string.no_app, Toast.LENGTH_LONG).show();
        }
    }

    void result(boolean success, Intent data) {
        Uri chosen = capture;
        if (chosen == null && data != null && data.getData() != null
                && "content".equals(data.getData().getScheme())
                && !(host.getPackageName() + ".photos").equals(data.getData().getAuthority())) {
            chosen = data.getData();
        }
        if (capture != null) {
            host.revokeUriPermission(capture, Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        if (receiver != null) {
            receiver.onReceiveValue(success && chosen != null ? new Uri[]{chosen} : null);
        }
        receiver = null;
        capture = null;
    }

    void cancel() {
        result(false, null);
    }

    void clearCache() {
        File[] files = new File(host.getCacheDir(), "camera").listFiles();
        if (files != null) {
            for (File file : files) file.delete();
        }
    }
}
