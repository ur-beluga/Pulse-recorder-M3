package com.pulse.recorder;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebViewAssetLoader;
import java.io.*;
import java.nio.file.Files;

public class MainActivity extends ComponentActivity {
    private WebView web;
    private FrameLayout root;
    private PermissionRequest pending;

    private final ActivityResultLauncher<String> askMic = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
            if (pending == null) return;
            if (granted) pending.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            else pending.deny();
            pending = null;
        });

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web);
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);

        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    boolean ours = "appassets.androidplatform.net".equals(request.getOrigin().getHost());
                    boolean audio = java.util.Arrays.asList(request.getResources())
                        .contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
                    if (!ours || !audio) { request.deny(); return; }
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                    } else {
                        pending = request;
                        askMic.launch(Manifest.permission.RECORD_AUDIO);
                    }
                });
            }
        });
        web.addJavascriptInterface(new Bridge(), "AndroidApp");

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                web.evaluateJavascript("window.pulseBack && window.pulseBack()", handled -> {
                    if (!"true".equals(handled)) moveTaskToBack(true);
                });
            }
        });
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html");
    }

    @Override
    protected void onDestroy() {
        stopService(new Intent(this, RecService.class));
        web.destroy();
        super.onDestroy();
    }

    private void toast(String m) {
        runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
    }

    // Receives audio from the page in pieces, then saves or shares it
    private class Bridge {
        private File file;

        @JavascriptInterface
        public void begin(String name) {
            file = new File(getCacheDir(), new File(name).getName());
            file.delete();
        }

        @JavascriptInterface
        public void chunk(String base64) {
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(Base64.decode(base64, Base64.DEFAULT));
            } catch (IOException e) { toast("Couldn't prepare the file"); }
        }

        @JavascriptInterface
        public void finish(String action, String mime) {
            String type = mime.split(";")[0];
            try {
                if (action.equals("share")) {
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, "com.pulse.recorder.files", file);
                    Intent send = new Intent(Intent.ACTION_SEND).setType(type)
                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    send.setClipData(android.content.ClipData.newRawUri("", uri));
                    startActivity(Intent.createChooser(send, "Share clip"));
                } else {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Downloads.DISPLAY_NAME, file.getName());
                    v.put(MediaStore.Downloads.MIME_TYPE, type);
                    v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        Files.copy(file.toPath(), out);
                    }
                    toast("Saved to Downloads");
                }
            } catch (Exception e) { toast("Couldn't " + action + " the clip"); }
        }

        @JavascriptInterface
        public void awake(boolean on) {
            runOnUiThread(() -> {
                // the service keeps the mic alive with the screen off
                Intent rec = new Intent(MainActivity.this, RecService.class);
                if (!on) stopService(rec);
                else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                    startForegroundService(rec);
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        @JavascriptInterface
        public void bars(String color, boolean dark) {
            runOnUiThread(() -> {
                root.setBackgroundColor(Color.parseColor(color));
                getWindow().setStatusBarColor(Color.parseColor(color));
                getWindow().setNavigationBarColor(Color.parseColor(color));
                WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), root);
                c.setAppearanceLightStatusBars(!dark);
                c.setAppearanceLightNavigationBars(!dark);
            });
        }
    }
}
