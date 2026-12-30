package dev.electroundead.gboardvoice.tts;

import android.app.PendingIntent;
import android.app.StatusBarManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/**
 * Quick Settings tile ("Озвучить буфер / Стоп") that reads the system clipboard aloud
 * from any screen (websites, Telegram channels, readers) without opening the keyboard,
 * and stops playback on a second tap.
 */
public final class TtsQuickTileService extends TileService {
    private static final int REQ_CLIPBOARD_TRAMPOLINE = 49108;

    /** Prompts Android 13+ system dialog to add this tile directly to the Quick Settings shade. */
    public static void requestAddTile(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(appCtx,
                    "Откройте шторку \u2192 Изменить \u2192 добавьте «Озвучить буфер»",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            StatusBarManager sbm = (StatusBarManager) appCtx.getSystemService(Context.STATUS_BAR_SERVICE);
            if (sbm == null) return;
            ComponentName cn = new ComponentName(appCtx, TtsQuickTileService.class);
            int iconRes = appCtx.getResources().getIdentifier(
                    "gboard_tts_tile_icon", "drawable", appCtx.getPackageName());
            Icon icon = Icon.createWithResource(appCtx,
                    iconRes != 0 ? iconRes : android.R.drawable.ic_lock_silent_mode_off);
            sbm.requestAddTileService(cn, "Озвучить буфер", icon, appCtx.getMainExecutor(), resultCode -> {
                if (resultCode == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                    Toast.makeText(appCtx, "Плитка «Озвучить буфер» добавлена в шторку", Toast.LENGTH_SHORT).show();
                } else if (resultCode == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                    Toast.makeText(appCtx, "Плитка уже добавлена в шторку", Toast.LENGTH_SHORT).show();
                }
            });
        } catch (Throwable ignored) {
            Toast.makeText(appCtx,
                    "Добавьте плитку «Озвучить буфер» в редакторе шторки",
                    Toast.LENGTH_LONG).show();
        }
    }

    /** Requests Android to refresh the Quick Settings tile state when playback starts or stops. */
    public static void requestSync(Context context) {
        if (context == null || Build.VERSION.SDK_INT < 24) return;
        Context appCtx = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        try {
            TileService.requestListeningState(appCtx, new ComponentName(appCtx, TtsQuickTileService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        syncTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (TtsBridge.isSpeaking()) {
            TtsBridge.stop();
            syncTile();
            return;
        }
        String clip = TtsBridge.sanitizeText(TtsBridge.readClipboardText(this));
        if (!clip.isEmpty()) {
            TtsBridge.speakText(this, clip);
            syncTile();
            return;
        }
        launchClipboardTrampoline();
    }

    @SuppressWarnings("deprecation")
    private void launchClipboardTrampoline() {
        try {
            Intent intent = new Intent(this, TtsProcessTextActivity.class);
            intent.putExtra(TtsProcessTextActivity.EXTRA_READ_CLIPBOARD, true);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(
                        this,
                        REQ_CLIPBOARD_TRAMPOLINE,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                startActivityAndCollapse(pi);
            } else {
                startActivityAndCollapse(intent);
            }
        } catch (Throwable ignored) {
        }
    }

    private void syncTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean speaking = TtsBridge.isSpeaking();
        tile.setState(speaking ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(speaking ? "Стоп озвучка" : "Озвучить буфер");
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(speaking ? "Идёт чтение\u2026" : TtsBridge.activeEngineBadgeLabel(this));
        }
        tile.updateTile();
    }
}
