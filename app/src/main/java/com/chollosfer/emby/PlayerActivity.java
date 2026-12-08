package com.chollosfer.emby;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

// Reproductor nativo (ExoPlayer): reproduce el archivo original con el decodificador del propio aparato
// (MKV, HEVC, 4K, Dolby...) y, si algo no se puede, cambia solo a la versión compatible del servidor.
public class PlayerActivity extends Activity {
    private ExoPlayer player;
    private PlayerView view;
    private JSONObject cfg;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean enHls = false;
    private boolean terminada = false;
    private boolean cerrado = false;
    private boolean preferenciasAplicadas = false;

    private final Runnable tic = new Runnable() {
        @Override
        public void run() {
            informar("Sessions/Playing/Progress");
            handler.postDelayed(this, 10000);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try {
            cfg = new JSONObject(getIntent().getStringExtra("cfg"));
        } catch (Exception e) {
            finish();
            return;
        }

        view = new PlayerView(this);
        view.setBackgroundColor(0xFF000000);
        view.setControllerShowTimeoutMs(4000);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        setContentView(view);

        player = new ExoPlayer.Builder(this)
                .setSeekBackIncrementMs(10000)
                .setSeekForwardIncrementMs(10000)
                .build();
        view.setPlayer(player);
        player.setTrackSelectionParameters(
                player.getTrackSelectionParameters().buildUpon().setPreferredAudioLanguage("spa").build());

        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                if (!enHls) {
                    enHls = true;
                    Toast.makeText(PlayerActivity.this, "Cambiando a modo compatible...", Toast.LENGTH_SHORT).show();
                    cargar(true);
                } else {
                    Toast.makeText(PlayerActivity.this, "No se puede reproducir esto ahora mismo", Toast.LENGTH_LONG).show();
                    cerrar(false);
                }
            }

            @Override
            public void onPlaybackStateChanged(int estado) {
                if (estado == Player.STATE_ENDED) {
                    terminada = true;
                    cerrar(true);
                }
            }

            // Si el audio no está en español, se activan los subtítulos en español si existen.
            @Override
            public void onTracksChanged(Tracks tracks) {
                if (preferenciasAplicadas) return;
                boolean hayAudio = false;
                boolean espanol = false;
                for (Tracks.Group g : tracks.getGroups()) {
                    if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
                    hayAudio = true;
                    for (int i = 0; i < g.length; i++) {
                        if (!g.isTrackSelected(i)) continue;
                        String l = g.getTrackFormat(i).language;
                        if (l != null && (l.startsWith("es") || l.startsWith("spa"))) espanol = true;
                    }
                }
                if (!hayAudio) return;
                preferenciasAplicadas = true;
                if (!espanol) {
                    player.setTrackSelectionParameters(
                            player.getTrackSelectionParameters().buildUpon().setPreferredTextLanguage("spa").build());
                }
            }
        });

        cargar(false);
        view.requestFocus();
    }

    private void cargar(boolean hls) {
        try {
            long pos = hls ? Math.max(0, player.getCurrentPosition()) : cfg.optLong("posMs", 0);
            MediaItem.Builder mb = new MediaItem.Builder()
                    .setUri(hls ? cfg.getString("hls") : cfg.getString("directa"))
                    .setMediaMetadata(new MediaMetadata.Builder().setTitle(cfg.optString("titulo")).build());
            if (hls) {
                mb.setMimeType(MimeTypes.APPLICATION_M3U8);
            } else {
                JSONArray subs = cfg.optJSONArray("subs");
                if (subs != null && subs.length() > 0) {
                    List<MediaItem.SubtitleConfiguration> lista = new ArrayList<>();
                    for (int i = 0; i < subs.length(); i++) {
                        JSONObject s = subs.getJSONObject(i);
                        lista.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(s.getString("url")))
                                .setMimeType(MimeTypes.TEXT_VTT)
                                .setLanguage(s.isNull("idioma") ? null : s.optString("idioma"))
                                .setLabel(s.optString("etiqueta", "Subtitulos"))
                                .build());
                    }
                    mb.setSubtitleConfigurations(lista);
                }
            }
            player.setMediaItem(mb.build(), pos > 5000 ? pos : 0);
            player.prepare();
            player.setPlayWhenReady(true);
        } catch (Exception e) {
            cerrar(false);
        }
    }

    private void cerrar(boolean terminado) {
        if (cerrado) return;
        cerrado = true;
        informar(terminado ? "Sessions/Playing/Stopped" : "Sessions/Playing/Stopped");
        Intent r = new Intent();
        r.putExtra("ended", terminado);
        setResult(RESULT_OK, r);
        finish();
    }

    // Cuenta a Emby por dónde va, para que salga en "Continuar viendo".
    private void informar(final String ruta) {
        if (cfg == null) return;
        final long ticks = player == null ? 0 : player.getCurrentPosition() * 10000L;
        final boolean pausa = player != null && !player.isPlaying();
        final String base = cfg.optString("base");
        final String item = cfg.optString("itemId");
        final String ms = cfg.optString("msId");
        final String sesion = cfg.optString("sesion");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    URL u = new URL(base + "/" + ruta);
                    HttpURLConnection c = (HttpURLConnection) u.openConnection();
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("Content-Type", "application/json");
                    JSONObject j = new JSONObject();
                    j.put("ItemId", item);
                    j.put("MediaSourceId", ms);
                    j.put("PlaySessionId", sesion);
                    j.put("PositionTicks", ticks);
                    j.put("IsPaused", pausa);
                    byte[] d = j.toString().getBytes("UTF-8");
                    OutputStream o = c.getOutputStream();
                    o.write(d);
                    o.close();
                    c.getResponseCode();
                    c.disconnect();
                } catch (Exception ignorada) {
                }
            }
        }).start();
    }

    @Override
    protected void onStart() {
        super.onStart();
        informar("Sessions/Playing");
        handler.postDelayed(tic, 10000);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(tic);
        if (player != null && !cerrado) {
            player.pause();
            informar("Sessions/Playing/Progress");
        }
        super.onStop();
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
        cerrar(false);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(tic);
        if (player != null) {
            if (!cerrado) informar("Sessions/Playing/Stopped");
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
