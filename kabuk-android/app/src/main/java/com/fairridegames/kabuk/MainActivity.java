package com.fairridegames.kabuk;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/** Oyunu uygulamanin icindeki dosyalardan acar; internet gerekmez. */
public class MainActivity extends Activity {
    private static final String HOST = "oyun.kabuk.local";
    private WebView web;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.setBackgroundColor(0xff1b2a66);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setHapticFeedbackEnabled(false);
        web.setLongClickable(false);
        web.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { return true; }
        });
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String path = r.getUrl().getPath();
                if (HOST.equals(r.getUrl().getHost()) && path != null && !path.contains("..")) {
                    if (path.equals("/")) path = "/index.html";
                    try {
                        String m = type(path);
                        return new WebResourceResponse(m, m.startsWith("font") || m.startsWith("audio") ? null : "utf-8", getAssets().open("www" + path));
                    } catch (IOException e) { /* asagida bos yanit */ }
                }
                if (net(r.getUrl())) return null; /* iki kisilik mod: Firebase */
                return new WebResourceResponse("text/plain", "utf-8", 404, "Yok", null, new ByteArrayInputStream(new byte[0]));
            }
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOST.equals(r.getUrl().getHost())) return false;
                /* Gizlilik sayfasi telefonun tarayicisinda acilir, baska adrese cikilmaz */
                if ("https://kabuk.web.app/gizlilik.html".equals(r.getUrl().toString()))
                    try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, r.getUrl())); } catch (RuntimeException e) { /* tarayici yok */ }
                return true;
            }
            /* Bellek azalip goruntu motoru kapanirsa uygulama cokmesin, yeniden acilsin */
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { recreate(); return true; }
        });
        /* Android 15+ kenardan kenara cizer: kamera centigi oyunun dugmelerini kapatmasin */
        final FrameLayout kok = new FrameLayout(this);
        kok.setBackgroundColor(0xff1b2a66);
        kok.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        if (Build.VERSION.SDK_INT >= 30) kok.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets w) {
                Insets c = w.getInsets(WindowInsets.Type.displayCutout());
                int k = w.isVisible(WindowInsets.Type.ime()) ? w.getInsets(WindowInsets.Type.ime()).bottom : 0;
                v.setPadding(c.left, c.top, c.right, Math.max(c.bottom, k));
                return WindowInsets.CONSUMED;
            }
        });
        setContentView(kok);
        web.loadUrl("https://" + HOST + "/index.html");
        full();
    }

    /** Disariya yalnizca Firebase adreslerine cikilir. */
    private static boolean net(android.net.Uri u) {
        String h = u.getHost();
        return "https".equals(u.getScheme()) && h != null && (h.equals("identitytoolkit.googleapis.com") || h.equals("securetoken.googleapis.com")
            || h.endsWith(".firebasedatabase.app") || h.endsWith(".firebaseio.com"));
    }

    private static String type(String p) {
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".wav")) return "audio/wav";
        if (p.endsWith(".mp3")) return "audio/mpeg";
        if (p.endsWith(".js")) return "text/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".woff2")) return "font/woff2";
        return "text/plain";
    }

    private void full() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) full(); }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.kabukGeri?kabukGeri():0", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) { if (!"1".equals(v)) finish(); }
        });
    }

    @Override protected void onPause() {
        web.evaluateJavascript("window.kabukArka&&kabukArka()", null);
        web.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        web.onResume();
        web.evaluateJavascript("window.kabukOn&&kabukOn()", null);
        full();
    }

    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
}
