package com.automaster.ai;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.webkit.WebSettings;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewClientCompat;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {
    private static final String APP_ORIGIN = "https://appassets.androidplatform.net";
    private WebView web;
    private ValueCallback<Uri[]> uploadCallback;
    private ActivityResultLauncher<Intent> filePicker;
    private File docsDir;
    private WebViewAssetLoader assetLoader;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        docsDir = new File(getFilesDir(), "manuals");
        if (!docsDir.exists()) docsDir.mkdirs();

        filePicker = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            Uri selected = (result.getResultCode() == Activity.RESULT_OK && result.getData() != null)
                    ? result.getData().getData() : null;
            if (uploadCallback != null) {
                uploadCallback.onReceiveValue(selected == null ? null : new Uri[]{selected});
                uploadCallback = null;
            }
            if (selected != null) importUri(selected);
        });

        assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        setContentView(web);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        web.setWebViewClient(new WebViewClientCompat() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (APP_ORIGIN.equals(uri.getScheme() + "://" + uri.getHost())) return false;
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (uploadCallback != null) uploadCallback.onReceiveValue(null);
                uploadCallback = callback;
                launchDocumentPicker();
                return true;
            }
        });
        web.addJavascriptInterface(new NativeBridge(), "Android");
        web.loadUrl(APP_ORIGIN + "/assets/index.html");
    }

    private void launchDocumentPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
        filePicker.launch(intent);
    }

    private class NativeBridge {
        @JavascriptInterface public void importDocument() {
            runOnUiThread(() -> launchDocumentPicker());
        }
        @JavascriptInterface public void openDocument(String name) {
            runOnUiThread(() -> {
                try {
                    File file = safeDocument(name);
                    if (!file.isFile()) throw new IOException("Файл не найден");
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".provider", file);
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    intent.setDataAndType(uri, file.getName().toLowerCase().endsWith(".pdf") ? "application/pdf" : "image/*");
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Не удалось открыть файл: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        }
        @JavascriptInterface public void deleteDocument(String name) {
            runOnUiThread(() -> {
                try { File file = safeDocument(name); if (file.isFile()) file.delete(); }
                catch (Exception ignored) { }
            });
        }
    }

    private File safeDocument(String name) throws IOException {
        if (name == null || name.isEmpty() || !name.matches("[A-Za-z0-9_.-]+")) throw new IOException("Некорректное имя файла");
        File file = new File(docsDir, name).getCanonicalFile();
        if (!file.getParentFile().equals(docsDir.getCanonicalFile())) throw new IOException("Недопустимый путь");
        return file;
    }

    private void importUri(Uri uri) {
        try {
            String mime = getContentResolver().getType(uri);
            if (mime == null || !(mime.equals("application/pdf") || mime.startsWith("image/"))) {
                throw new IOException("Поддерживаются только PDF и изображения");
            }
            String extension = mime.equals("application/pdf") ? ".pdf" : ".img";
            File output = new File(docsDir, "manual_" + UUID.randomUUID() + extension);
            try (InputStream input = getContentResolver().openInputStream(uri);
                 OutputStream stream = new FileOutputStream(output)) {
                if (input == null) throw new IOException("Не удалось открыть документ");
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) > 0) stream.write(buffer, 0, count);
            }
            String name = output.getName();
            web.post(() -> web.evaluateJavascript(
                    "window.onNativeDocumentAdded && window.onNativeDocumentAdded('" + name + "')", null));
        } catch (Exception e) {
            Toast.makeText(this, "Ошибка импорта: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (web != null) { web.removeJavascriptInterface("Android"); web.destroy(); web = null; }
        super.onDestroy();
    }
}
