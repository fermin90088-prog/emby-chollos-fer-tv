package com.chollosfer.emby;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;

// Abre la web de Emby Chollos Fer a pantalla completa. Todo el contenido y las mejoras llegan desde la web,
// así que la app no hay que actualizarla cuando cambia algo. El vídeo lo reproduce el reproductor nativo.
public class MainActivity extends Activity {
    private static final String URL = "https://emby-chollos-fer.glideos.app/";
    private static final int PEDIDO_VIDEO = 77;
    private WebView web;
    private FrameLayout raiz;
    private ImageView bienvenida;

    public class Puente {
        @JavascriptInterface
        public void reproducir(final String json) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                    i.putExtra("cfg", json);
                    startActivityForResult(i, PEDIDO_VIDEO);
                }
            });
        }

        @JavascriptInterface
        public String version() {
            return "2";
        }
    }

    private void quitarBienvenida() {
        if (bienvenida == null) return;
        final ImageView b = bienvenida;
        bienvenida = null;
        b.animate().alpha(0f).setDuration(500).withEndAction(new Runnable() {
            @Override
            public void run() {
                raiz.removeView(b);
            }
        }).start();
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(0xFF0A0A0A);

        // Mientras carga la web se ve el logo de Emby Chollos Fer.
        bienvenida = new ImageView(this);
        bienvenida.setBackgroundColor(0xFF0A0A0A);
        bienvenida.setImageResource(R.drawable.logo);
        bienvenida.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int margen = (int) (getResources().getDisplayMetrics().density * 70);
        bienvenida.setPadding(margen, margen, margen, margen);

        raiz = new FrameLayout(this);
        raiz.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        raiz.addView(bienvenida, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(raiz);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setUserAgentString(s.getUserAgentString() + " ChollosFerTV");

        web.addJavascriptInterface(new Puente(), "ChollosNative");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Solo se navega dentro de la propia app.
                return !request.getUrl().getHost().endsWith("glideos.app");
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                quitarBienvenida();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    String html = "<html><body style='background:#0a0a0a;color:#fff;font-family:sans-serif;text-align:center;padding-top:20vh'>"
                            + "<h2>Sin conexion</h2><p>Revisa tu internet y vuelve a intentarlo.</p>"
                            + "<p><a href='" + URL + "' style='color:#fff;font-size:1.4em;padding:12px 28px;border:2px solid #fff;border-radius:30px;text-decoration:none'>Reintentar</a></p>"
                            + "</body></html>";
                    view.loadDataWithBaseURL(URL, html, "text/html", "utf-8", null);
                }
            }
        });

        web.setFocusable(true);
        web.requestFocus();

        if (saved != null) {
            web.restoreState(saved);
        } else {
            web.loadUrl(URL);
        }
    }

    @Override
    protected void onActivityResult(int pedido, int resultado, Intent datos) {
        super.onActivityResult(pedido, resultado, datos);
        if (pedido == PEDIDO_VIDEO) {
            boolean terminado = datos != null && datos.getBooleanExtra("ended", false);
            web.evaluateJavascript("window.dispatchEvent(new CustomEvent('nativo-fin',{detail:{ended:" + terminado + "}}))", null);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
