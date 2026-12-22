package com.automaster.ai;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import java.io.*;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {
    private WebView web;
    private ValueCallback<Uri[]> uploadCallback;
    private ActivityResultLauncher<Intent> filePicker;
    private File docsDir;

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

        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (uploadCallback != null) uploadCallback.onReceiveValue(null);
                uploadCallback = callback;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf","image/*"});
                filePicker.launch(i);
                return true;
            }
        });
        web.addJavascriptInterface(new NativeBridge(), "Android");
        web.loadUrl("file:///android_asset/index.html");
    }

    private class NativeBridge {
        @JavascriptInterface public void importDocument() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf","image/*"});
                filePicker.launch(i);
            });
        }
        @JavascriptInterface public void openDocument(String name) {
            runOnUiThread(() -> {
                try {
                    File f = new File(docsDir, new File(name).getName());
                    if (!f.isFile()) throw new IOException("Файл не найден");
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName()+".provider", f);
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(uri, f.getName().toLowerCase().endsWith(".pdf") ? "application/pdf" : "image/*");
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(view);
                } catch(Exception e) { Toast.makeText(MainActivity.this,"Не удалось открыть файл: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
            });
        }
        @JavascriptInterface public void deleteDocument(String name) {
            runOnUiThread(() -> {
                File f = new File(docsDir, new File(name).getName());
                if (f.isFile()) f.delete();
            });
        }
    }

    private void importUri(Uri uri) {
        try {
            String mime = getContentResolver().getType(uri);
            if (mime == null || !(mime.equals("application/pdf") || mime.startsWith("image/"))) {
                throw new IOException("Поддерживаются только PDF и изображения");
            }
            String ext = mime.equals("application/pdf") ? ".pdf" : ".img";
            File out = new File(docsDir, "manual_" + UUID.randomUUID() + ext);
            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream os = new FileOutputStream(out)) {
                if (in == null) throw new IOException("Не удалось открыть выбранный документ");
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) os.write(buf,0,n);
            }
            String name = out.getName();
            web.evaluateJavascript("window.onNativeDocumentAdded && window.onNativeDocumentAdded('" + name + "','" + name + "')", null);
        } catch(Exception e) {
            Toast.makeText(this,"Ошибка импорта: "+e.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
