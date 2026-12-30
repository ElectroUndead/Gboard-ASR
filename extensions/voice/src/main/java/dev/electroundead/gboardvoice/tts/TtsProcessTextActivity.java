package dev.electroundead.gboardvoice.tts;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

/**
 * Invisible translucent Activity handling system-wide text-to-speech triggers without
 * opening the keyboard or leaving the current browser/app:
 * <ul>
 *   <li>{@link Intent#ACTION_PROCESS_TEXT} — "Озвучить (Gboard)" in text selection toolbar.</li>
 *   <li>{@link Intent#ACTION_SEND} ({@code text/plain}) — "Озвучить (Gboard)" in Share sheet.</li>
 *   <li>{@link #EXTRA_READ_CLIPBOARD} — 1-frame focus trampoline used by {@link TtsQuickTileService}
 *       when Android 10+ restricts background clipboard reads.</li>
 * </ul>
 */
public final class TtsProcessTextActivity extends Activity {
    public static final String EXTRA_READ_CLIPBOARD =
            "dev.electroundead.gboardvoice.tts.EXTRA_READ_CLIPBOARD";
    public static final String EXTRA_SHOW_SPEED_SHEET =
            "dev.electroundead.gboardvoice.tts.EXTRA_SHOW_SPEED_SHEET";
    private static final long CLIPBOARD_FOCUS_TIMEOUT_MS = 750L;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean awaitingClipboardFocus = false;
    private boolean handled = false;
    private final Runnable clipboardTimeout = this::readClipboardAndFinish;

    /**
     * Extracts plain text from {@link Intent#ACTION_PROCESS_TEXT} or {@link Intent#ACTION_SEND}.
     * Uses {@code getCharSequenceExtra} first because browsers/WebViews often pass {@code Spannable}.
     */
    public static String extractIntentText(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        CharSequence raw = null;
        if (Intent.ACTION_PROCESS_TEXT.equals(action)) {
            raw = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            if (raw == null) raw = intent.getStringExtra(Intent.EXTRA_PROCESS_TEXT);
        } else if (Intent.ACTION_SEND.equals(action)) {
            raw = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (raw == null) raw = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (raw == null) raw = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        }
        if (raw == null) return null;
        String sanitized = TtsBridge.sanitizeText(raw.toString());
        return sanitized.isEmpty() ? null : sanitized;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);

        Intent intent = getIntent();
        if (intent != null && intent.getBooleanExtra(EXTRA_SHOW_SPEED_SHEET, false)) {
            setContentView(TtsSpeedSheet.buildContentView(this, this::finishSilently));
            return;
        }
        if (intent != null && intent.getBooleanExtra(EXTRA_READ_CLIPBOARD, false)) {
            awaitingClipboardFocus = true;
            mainHandler.postDelayed(clipboardTimeout, CLIPBOARD_FOCUS_TIMEOUT_MS);
            return;
        }

        String text = extractIntentText(intent);
        if (text != null && !text.isEmpty()) {
            TtsBridge.speakText(this, text);
        } else {
            try {
                Toast.makeText(getApplicationContext(), "Нет текста для озвучки", Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        }
        finishSilently();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && awaitingClipboardFocus && !handled) {
            View decor = getWindow() != null ? getWindow().getDecorView() : null;
            if (decor != null) {
                decor.post(this::readClipboardAndFinish);
            } else {
                readClipboardAndFinish();
            }
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(clipboardTimeout);
        super.onDestroy();
    }

    private void readClipboardAndFinish() {
        if (handled) return;
        handled = true;
        awaitingClipboardFocus = false;
        mainHandler.removeCallbacks(clipboardTimeout);
        TtsBridge.speakClipboard(this);
        finishSilently();
    }

    private void finishSilently() {
        if (!isFinishing()) {
            finish();
        }
        overridePendingTransition(0, 0);
    }
}
