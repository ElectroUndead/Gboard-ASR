package dev.electroundead.gboardvoice.tts;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.text.InputType;
import android.util.Log;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;

import dev.electroundead.gboardvoice.VoiceRuntime;
import dev.electroundead.gboardvoice.VoiceSettings;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bridge between Gboard ASR and Android TextToSpeech engines (including MyTTS
 * {@code com.andreykamd.mykeyboard.tts}, Google TTS, Vivo TTS, RHVoice, etc.).
 *
 * <p>Supports headless speech synthesis with custom voice selection, speech rate, pitch,
 * smart text cleaning (URL/Markdown/emoji removal), dedicated clipboard reading,
 * sentence-chunked playback with a floating Material 3 mini-player, and 1-tap WAV-to-M4A audio
 * export and sharing via {@link TtsAudioProvider}.</p>
 */
@SuppressWarnings("unused")
public final class TtsBridge {
    private static final String TAG = "GboardTts";

    public static final String MYTTS_PACKAGE = "com.andreykamd.mykeyboard.tts";
    public static final String MYTTS_SETUP_ACTIVITY = "com.andreykamd.mykeyboard.tts.SetupActivity";
    public static final String ACTION_PICK_VOICE = "com.andreykamd.mykeyboard.tts.PICK_VOICE";
    public static final String ACTION_ADD_STRESS = "com.andreykamd.mykeyboard.tts.ADD_STRESS";
    public static final String EXTRA_WORD = "word";

    public static final String ENGINE_AUTO = "auto";
    public static final String ENGINE_BUILTIN_SILERO = "builtin_silero";
    public static final String ENGINE_BUILTIN_SHERPA = "builtin_sherpa";
    public static final String ENGINE_MYTTS = "mytts";
    public static final String ENGINE_SYSTEM = "system";

    private static final int MAX_CHUNK_CHARS = 1800;
    static final int MAX_TOTAL_CHARS = 20000;
    private static final long SPEAK_GRACE_MS = 900L;
    private static final long INIT_TIMEOUT_MS = 6000L;
    private static volatile Handler sMainHandler;

    private static void postMain(Runnable r) {
        if (r == null) return;
        Handler h = sMainHandler;
        if (h == null) {
            Looper looper = Looper.getMainLooper();
            if (looper == null) return;
            h = new Handler(looper);
            sMainHandler = h;
        }
        h.post(r);
    }

    private static final Object LOCK = new Object();
    private static TextToSpeech tts;
    private static boolean ttsReady = false;
    private static boolean ttsInitializing = false;
    private static long ttsInitStartedMs = 0L;
    private static String boundEngineKey = null;
    private static String appliedVoiceName = null;
    private static boolean allowFallbackOnError = false;
    private static String pendingText = null;
    private static ExportJob pendingExport = null;
    private static ExportJob activeExport = null;
    private static final List<VoicesCallback> pendingVoiceCallbacks = new ArrayList<>();
    private static volatile boolean speaking = false;
    private static volatile long lastSpeakStartMs = 0L;
    private static volatile Context lastAppContext = null;

    private static List<String> activeChunks = Collections.emptyList();
    private static int activeChunkIndex = 0;
    private static final Map<String, Integer> utteranceChunkIndex = new HashMap<>();
    private static String lastUtteranceId = null;

    private static final class ExportJob {
        final Context appCtx;
        final List<String> chunks;
        final List<File> wavFiles = new ArrayList<>();
        int nextIndex = 0;
        String activeUtteranceId = null;

        ExportJob(Context appCtx, List<String> chunks) {
            this.appCtx = appCtx;
            this.chunks = chunks;
        }
    }

    /** Descriptor for an installed Android TTS engine. */
    public static final class EngineEntry {
        public final String packageName;
        public final String label;
        public final boolean isMyTts;

        public EngineEntry(String packageName, String label, boolean isMyTts) {
            this.packageName = packageName;
            this.label = label;
            this.isMyTts = isMyTts;
        }
    }

    /** Descriptor for a voice exposed by an Android TTS engine via {@code TextToSpeech.getVoices()}. */
    public static final class VoiceEntry {
        public final String name;
        public final String displayName;
        public final String localeTag;
        public final String languageCode;
        public final boolean offline;
        public final int quality;

        public VoiceEntry(String name, String displayName, String localeTag,
                          String languageCode, boolean offline, int quality) {
            this.name = name;
            this.displayName = displayName;
            this.localeTag = localeTag;
            this.languageCode = languageCode;
            this.offline = offline;
            this.quality = quality;
        }
    }

    public interface VoicesCallback {
        void onVoicesLoaded(List<VoiceEntry> voices);
    }

    private TtsBridge() {}

    public static String normalizeEngineMode(String mode) {
        if (mode == null) return ENGINE_AUTO;
        String m = mode.trim();
        if (m.isEmpty() || ENGINE_AUTO.equals(m)) return ENGINE_AUTO;
        if (ENGINE_BUILTIN_SILERO.equals(m)) return ENGINE_BUILTIN_SILERO;
        if (ENGINE_BUILTIN_SHERPA.equals(m)) return ENGINE_BUILTIN_SHERPA;
        if (ENGINE_MYTTS.equals(m)) return ENGINE_MYTTS;
        if (ENGINE_SYSTEM.equals(m)) return ENGINE_SYSTEM;
        if (m.contains(".")) return m;
        return ENGINE_AUTO;
    }

    /** True when TTS should run through our built-in Silero v5 (RuVoice 48 kHz) offline engine. */
    public static boolean shouldUseBuiltinSilero(Context context) {
        if (context == null) return false;
        String mode = normalizeEngineMode(VoiceSettings.getTtsEngine(context));
        if (ENGINE_BUILTIN_SILERO.equals(mode)) return true;
        if (ENGINE_AUTO.equals(mode)) {
            return SileroTtsEngine.isInstalled(context);
        }
        return false;
    }

    /** True when TTS should run through our built-in Sherpa-ONNX Piper offline engine. */
    public static boolean shouldUseBuiltinSherpa(Context context) {
        if (context == null) return false;
        String mode = normalizeEngineMode(VoiceSettings.getTtsEngine(context));
        if (ENGINE_BUILTIN_SHERPA.equals(mode)) return true;
        if (ENGINE_AUTO.equals(mode)) {
            if (SileroTtsEngine.isInstalled(context)) return false;
            return SherpaTtsEngine.hasAnyInstalledVoice(context);
        }
        return false;
    }

    public static boolean isMyTtsInstalled(Context context) {
        return isPackageInstalled(context, MYTTS_PACKAGE);
    }

    public static boolean isPackageInstalled(Context context, String pkg) {
        if (context == null || pkg == null || pkg.isEmpty()) return false;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return false;
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Resolves the Android TTS engine package to bind, or {@code null} for system default. */
    public static String resolveTargetEnginePackage(String engineMode, boolean myTtsInstalled) {
        String mode = normalizeEngineMode(engineMode);
        if (ENGINE_BUILTIN_SILERO.equals(mode)) return null;
        if (ENGINE_BUILTIN_SHERPA.equals(mode)) return null;
        if (ENGINE_SYSTEM.equals(mode)) return null;
        if (ENGINE_MYTTS.equals(mode)) return myTtsInstalled ? MYTTS_PACKAGE : null;
        if (ENGINE_AUTO.equals(mode)) return myTtsInstalled ? MYTTS_PACKAGE : null;
        return mode;
    }

    /** True when the currently configured TTS engine resolves to MyTTS. */
    public static boolean isMyTtsActiveEngine(Context context) {
        if (context == null) return false;
        if (shouldUseBuiltinSilero(context) || shouldUseBuiltinSherpa(context)) return false;
        String mode = normalizeEngineMode(VoiceSettings.getTtsEngine(context));
        String resolved = resolveTargetEnginePackage(mode, isMyTtsInstalled(context));
        return MYTTS_PACKAGE.equals(resolved);
    }

    /** Discovers all installed Android TTS engines via {@code android.intent.action.TTS_SERVICE}. */
    public static List<EngineEntry> listInstalledEngines(Context context) {
        List<EngineEntry> result = new ArrayList<>();
        if (context == null) return result;
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return result;
            Intent intent = new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE);
            List<ResolveInfo> services = pm.queryIntentServices(intent, 0);
            Set<String> seen = new HashSet<>();
            String selfPkg = context.getPackageName();
            if (services != null) {
                for (ResolveInfo ri : services) {
                    if (ri == null || ri.serviceInfo == null) continue;
                    String pkg = ri.serviceInfo.packageName;
                    if (pkg == null || pkg.equals(selfPkg) || !seen.add(pkg)) continue;
                    CharSequence labelCs = ri.loadLabel(pm);
                    String label = labelCs != null ? labelCs.toString().trim() : "";
                    if (label.isEmpty() && ri.serviceInfo.applicationInfo != null) {
                        CharSequence appLabel = ri.serviceInfo.applicationInfo.loadLabel(pm);
                        if (appLabel != null) label = appLabel.toString().trim();
                    }
                    if (label.isEmpty()) label = pkg;
                    boolean isMyTts = MYTTS_PACKAGE.equals(pkg);
                    if (isMyTts && !label.toLowerCase(Locale.ROOT).contains("mytts")) {
                        label = "MyTTS";
                    }
                    result.add(new EngineEntry(pkg, label, isMyTts));
                }
            }
            Collections.sort(result, (a, b) -> {
                if (a.isMyTts != b.isMyTts) return a.isMyTts ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            });
        } catch (Throwable t) {
            Log.w(TAG, "Failed to query TTS engines", t);
        }
        return result;
    }

    /** Short badge label describing the currently configured TTS engine for UI cards. */
    public static String activeEngineBadgeLabel(Context context) {
        if (context == null) return TtsI18n.tr("Авто", "Auto");
        if (shouldUseBuiltinSilero(context)) {
            SileroTtsEngine.Speaker spk = SileroTtsEngine.resolveActiveSpeaker(context);
            return "RuVoice · " + spk.displayName();
        }
        if (shouldUseBuiltinSherpa(context)) {
            SherpaTtsEngine.VoiceModel vm = SherpaTtsEngine.resolveActiveVoice(context);
            return vm != null
                    ? TtsI18n.tr("Офлайн · ", "Offline · ") + vm.displayName()
                    : TtsI18n.tr("Встроенный TTS", "Built-in TTS");
        }
        String mode = normalizeEngineMode(VoiceSettings.getTtsEngine(context));
        if (ENGINE_SYSTEM.equals(mode)) {
            return TtsI18n.tr("Системный", "System");
        }
        if (ENGINE_MYTTS.equals(mode)) {
            return "MyTTS";
        }
        if (ENGINE_AUTO.equals(mode)) {
            return isMyTtsInstalled(context) ? "MyTTS" : TtsI18n.tr("Авто", "Auto");
        }
        if ("com.google.android.tts".equals(mode)) return "Google TTS";
        for (EngineEntry e : listInstalledEngines(context)) {
            if (mode.equals(e.packageName)) return e.label;
        }
        return mode;
    }

    /** Loads available voices from the currently configured TTS engine asynchronously. */
    public static void loadAvailableVoices(Context context, VoicesCallback callback) {
        if (callback == null) return;
        if (context == null) {
            postMain(() -> callback.onVoicesLoaded(Collections.emptyList()));
            return;
        }
        Context appCtx = context.getApplicationContext();
        if (appCtx == null) appCtx = context;
        rememberContext(appCtx);

        String mode = normalizeEngineMode(VoiceSettings.getTtsEngine(appCtx));
        boolean hasMyTts = isMyTtsInstalled(appCtx);
        String targetEngine = resolveTargetEnginePackage(mode, hasMyTts);
        if (targetEngine != null && !isPackageInstalled(appCtx, targetEngine)) {
            targetEngine = null;
        }
        String targetKey = targetEngine != null ? targetEngine : "";
        boolean allowFallback = ENGINE_AUTO.equals(mode) && targetEngine != null;

        synchronized (LOCK) {
            if (tts != null && boundEngineKey != null && !boundEngineKey.equals(targetKey)) {
                shutdownLocked();
            }
            if (isInitStalledLocked()) {
                Log.w(TAG, "TTS init timed out for engine=" + boundEngineKey + ", resetting");
                shutdownLocked();
            }
            if (tts != null && ttsReady) {
                List<VoiceEntry> voices = snapshotVoicesLocked();
                postMain(() -> callback.onVoicesLoaded(voices));
                return;
            }
            pendingVoiceCallbacks.add(callback);
            allowFallbackOnError = allowFallback;
            if (!ttsInitializing) {
                initLocked(appCtx, targetEngine);
            }
        }
    }

    private static List<VoiceEntry> snapshotVoicesLocked() {
        if (tts == null || !ttsReady) return Collections.emptyList();
        try {
            Set<Voice> raw = tts.getVoices();
            if (raw == null || raw.isEmpty()) return Collections.emptyList();
            List<VoiceEntry> entries = new ArrayList<>();
            for (Voice v : raw) {
                if (v == null || v.getName() == null) continue;
                Set<String> features = v.getFeatures();
                if (features != null && features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                    continue;
                }
                Locale loc = v.getLocale();
                String lang = loc != null ? loc.getLanguage().toLowerCase(Locale.ROOT) : "";
                String tag = loc != null ? loc.toLanguageTag() : "";
                boolean offline = !v.isNetworkConnectionRequired();
                String display = formatVoiceDisplayName(v.getName(), loc, offline);
                entries.add(new VoiceEntry(v.getName(), display, tag, lang, offline, v.getQuality()));
            }
            sortVoiceEntries(entries, Locale.getDefault().getLanguage().toLowerCase(Locale.ROOT));
            return entries;
        } catch (Throwable t) {
            Log.w(TAG, "getVoices() failed", t);
            return Collections.emptyList();
        }
    }

    public static String formatVoiceDisplayName(String rawName, Locale locale, boolean offline) {
        if (rawName == null) return "";
        String cleaned = rawName.trim();
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (lower.endsWith("-local")) {
            cleaned = cleaned.substring(0, cleaned.length() - 6);
        } else if (lower.endsWith("-network")) {
            cleaned = cleaned.substring(0, cleaned.length() - 8);
        }
        String langLabel = "";
        if (locale != null && !locale.getLanguage().isEmpty()) {
            String disp = locale.getDisplayLanguage(Locale.getDefault());
            if (disp != null && !disp.isEmpty()) {
                langLabel = Character.toUpperCase(disp.charAt(0)) + disp.substring(1);
            }
        }
        String shortId = cleaned;
        int xIdx = cleaned.toLowerCase(Locale.ROOT).indexOf("-x-");
        if (xIdx > 0 && xIdx + 3 < cleaned.length()) {
            shortId = cleaned.substring(xIdx + 3).toUpperCase(Locale.ROOT);
        }
        if (!langLabel.isEmpty() && !shortId.equalsIgnoreCase(langLabel)) {
            return langLabel + " \u00b7 " + shortId;
        }
        return shortId;
    }

    public static void sortVoiceEntries(List<VoiceEntry> entries, String preferredLang) {
        if (entries == null || entries.size() <= 1) return;
        final String pref = preferredLang != null ? preferredLang.toLowerCase(Locale.ROOT) : "";
        Collections.sort(entries, new Comparator<VoiceEntry>() {
            @Override
            public int compare(VoiceEntry a, VoiceEntry b) {
                int pa = langPriority(a.languageCode, pref);
                int pb = langPriority(b.languageCode, pref);
                if (pa != pb) return Integer.compare(pa, pb);
                if (a.offline != b.offline) return a.offline ? -1 : 1;
                if (a.quality != b.quality) return Integer.compare(b.quality, a.quality);
                return a.displayName.compareToIgnoreCase(b.displayName);
            }
        });
    }

    private static int langPriority(String lang, String preferred) {
        if (lang == null) return 4;
        if (!preferred.isEmpty() && preferred.equals(lang)) return 0;
        if ("ru".equals(lang)) return 1;
        if ("en".equals(lang)) return 2;
        return 3;
    }

    public static boolean isSpeaking() {
        if (SileroTtsEngine.isSpeaking()) return true;
        if (SherpaTtsEngine.isSpeaking()) return true;
        synchronized (LOCK) {
            if (tts != null && ttsReady) {
                try {
                    if (tts.isSpeaking()) return true;
                } catch (Throwable ignored) {
                }
                if (speaking && (SystemClock.uptimeMillis() - lastSpeakStartMs) < SPEAK_GRACE_MS) {
                    return true;
                }
                speaking = false;
                return false;
            }
            return speaking && (SystemClock.uptimeMillis() - lastSpeakStartMs) < SPEAK_GRACE_MS;
        }
    }

    /** Returns true when the EditorInfo represents a password input field (never read aloud). */
    public static boolean isPasswordInputType(int inputType) {
        int cls = inputType & InputType.TYPE_MASK_CLASS;
        int var = inputType & InputType.TYPE_MASK_VARIATION;
        if (cls == InputType.TYPE_CLASS_TEXT) {
            return var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                    || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                    || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
        }
        if (cls == InputType.TYPE_CLASS_NUMBER) {
            return var == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        }
        return false;
    }

    /**
     * Speaks from the dictation overlay: stops if active, otherwise speaks modal transcript if
     * non-empty, or falls back to editor selection / field / clipboard.
     */
    public static boolean speakOrStopFromOverlay(
            InputMethodService ims,
            boolean directEditorInsert,
            String modalTranscript) {
        if (ims == null) return false;
        if (isSpeaking()) {
            stop();
            showToast(ims, "Озвучка остановлена");
            return false;
        }
        if (!directEditorInsert && modalTranscript != null && !modalTranscript.trim().isEmpty()) {
            return speakText(ims, modalTranscript);
        }
        return speakOrStop(ims);
    }

    /**
     * Toggles speech playback: stops if already speaking, otherwise extracts text from
     * selection -> input field -> clipboard and speaks it.
     */
    public static boolean speakOrStop(InputMethodService ims) {
        if (ims == null) return false;
        if (isSpeaking()) {
            stop();
            showToast(ims, "Озвучка остановлена");
            return true;
        }
        EditorInfo ei = ims.getCurrentInputEditorInfo();
        if (ei != null && isPasswordInputType(ei.inputType)) {
            showToast(ims, "Озвучка отключена в поле пароля");
            return false;
        }
        String text = extractTextToSpeak(ims);
        if (text == null || text.isEmpty()) {
            showToast(ims, "Нет текста для озвучки");
            return false;
        }
        return speakText(ims, text);
    }

    /** Dedicated action: reads strictly from the system clipboard (or stops if already speaking). */
    public static boolean speakClipboard(Context context) {
        if (context == null) return false;
        if (isSpeaking()) {
            stop();
            showToast(context, "Озвучка остановлена");
            return true;
        }
        String clip = sanitizeText(readClipboardText(context));
        if (clip.isEmpty()) {
            showToast(context, "Буфер обмена пуст");
            return false;
        }
        return speakText(context, clip);
    }

    /** Speaks an arbitrary text string using the configured engine, voice, rate, and pitch. */
    public static boolean speakText(Context context, String rawText) {
        if (context == null) return false;
        rememberContext(context);
        Context appCtx = context.getApplicationContext();
        if (appCtx == null) appCtx = context;

        String prepared = prepareTextForSpeech(appCtx, rawText);
        if (prepared.isEmpty()) return false;

        if (shouldUseBuiltinSilero(appCtx)) {
            return speakViaBuiltinSilero(appCtx, prepared);
        }
        if (shouldUseBuiltinSherpa(appCtx)) {
            return speakViaBuiltinSherpa(appCtx, prepared);
        }

        String mode = normalizeEngineMode(VoiceSettings.getTtsEngine(appCtx));
        boolean hasMyTts = isMyTtsInstalled(appCtx);
        if (ENGINE_MYTTS.equals(mode) && !hasMyTts) {
            showToast(appCtx, "MyTTS не установлен \u2014 выберите другой движок в настройках озвучки");
            return false;
        }

        String targetEngine = resolveTargetEnginePackage(mode, hasMyTts);
        if (targetEngine != null && !isPackageInstalled(appCtx, targetEngine)) {
            targetEngine = null;
        }
        String targetKey = targetEngine != null ? targetEngine : "";
        boolean allowFallback = ENGINE_AUTO.equals(mode) && targetEngine != null;

        synchronized (LOCK) {
            if (tts != null && boundEngineKey != null && !boundEngineKey.equals(targetKey)) {
                shutdownLocked();
            }
            if (isInitStalledLocked()) {
                Log.w(TAG, "TTS init timed out for engine=" + boundEngineKey + ", resetting");
                shutdownLocked();
            }
            if (tts != null && ttsReady) {
                return speakChunksLocked(appCtx, splitIntoChunks(prepared, MAX_CHUNK_CHARS), 0, true);
            }
            pendingText = prepared;
            allowFallbackOnError = allowFallback;
            if (!ttsInitializing) {
                initLocked(appCtx, targetEngine);
            }
            return true;
        }
    }

    private static boolean speakViaBuiltinSilero(Context appCtx, String prepared) {
        SherpaTtsEngine.stop();
        synchronized (LOCK) {
            pendingText = null;
            if (tts != null) {
                try {
                    tts.stop();
                } catch (Throwable ignored) {
                }
            }
            speaking = false;
        }
        if (!SileroTtsEngine.isInstalled(appCtx)) {
            showToast(appCtx, TtsI18n.tr(
                    "Скачайте RuVoice (Silero v5) в Gboard ASR → Студия озвучки (TTS)",
                    "Download RuVoice (Silero v5) in Gboard ASR → TTS Studio"));
            return false;
        }
        List<String> chunks = splitIntoChunks(prepared, MAX_CHUNK_CHARS);
        if (chunks.isEmpty()) return false;
        return SileroTtsEngine.speakChunks(appCtx, chunks, 0, new SherpaTtsEngine.PlaybackCallbacks() {
            @Override
            public void onChunkProgress(int currentOneBased, int totalChunks) {
                InputMethodService ims = VoiceRuntime.getActiveIms();
                if (ims != null) {
                    TtsMiniPlayer.showOrUpdate(ims, currentOneBased, totalChunks);
                }
                notifyPlaybackUi(true, currentOneBased, totalChunks);
            }

            @Override
            public void onFinished() {
                TtsMiniPlayer.hide();
                notifyPlaybackUi(false, 0, 0);
            }

            @Override
            public void onError(String message) {
                TtsMiniPlayer.hide();
                notifyPlaybackUi(false, 0, 0);
                if (message != null && !message.isEmpty()) {
                    showToast(appCtx, message);
                }
            }
        });
    }

    private static boolean speakViaBuiltinSherpa(Context appCtx, String prepared) {
        SileroTtsEngine.stop();
        synchronized (LOCK) {
            pendingText = null;
            if (tts != null) {
                try {
                    tts.stop();
                } catch (Throwable ignored) {
                }
            }
            speaking = false;
        }
        List<String> chunks = splitIntoChunks(prepared, MAX_CHUNK_CHARS);
        if (chunks.isEmpty()) return false;
        return SherpaTtsEngine.speakChunks(appCtx, chunks, 0, new SherpaTtsEngine.PlaybackCallbacks() {
            @Override
            public void onChunkProgress(int currentOneBased, int totalChunks) {
                InputMethodService ims = VoiceRuntime.getActiveIms();
                if (ims != null) {
                    TtsMiniPlayer.showOrUpdate(ims, currentOneBased, totalChunks);
                }
                notifyPlaybackUi(true, currentOneBased, totalChunks);
            }

            @Override
            public void onFinished() {
                TtsMiniPlayer.hide();
                notifyPlaybackUi(false, 0, 0);
            }

            @Override
            public void onError(String message) {
                TtsMiniPlayer.hide();
                notifyPlaybackUi(false, 0, 0);
                if (message != null && !message.isEmpty()) {
                    showToast(appCtx, message);
                }
            }
        });
    }

    /** Restarts playback from the current chunk so live speed changes take effect immediately. */
    public static void restartFromCurrentChunk(Context context) {
        rememberContext(context);
        if (SileroTtsEngine.isSpeaking()) {
            SileroTtsEngine.restartFromCurrentChunk();
            return;
        }
        if (SherpaTtsEngine.isSpeaking()) {
            SherpaTtsEngine.restartFromCurrentChunk();
            return;
        }
        Context appCtx = lastAppContext != null ? lastAppContext : context;
        synchronized (LOCK) {
            if (tts == null || !ttsReady || activeChunks == null || activeChunks.isEmpty() || appCtx == null) return;
            int startIdx = Math.max(0, Math.min(activeChunkIndex, activeChunks.size() - 1));
            speakChunksLocked(appCtx, activeChunks, startIdx);
        }
    }

    private static volatile int lastNotifChunk = 1;
    private static volatile int lastNotifTotal = 1;

    /** Advances playback speed to the next preset step and restarts from the current chunk. */
    public static int cycleSpeedAndRestart(Context context) {
        Context appCtx = context != null ? context : lastAppContext;
        int next = TtsMiniPlayer.nextSpeedPercent(VoiceSettings.getTtsSpeechRatePercent(appCtx));
        return setSpeedPercentAndRestart(appCtx, next);
    }

    /** Steps playback speed up or down by {@code deltaPercent} (clamped to 50%..200%) and restarts. */
    public static int stepSpeedAndRestart(Context context, int deltaPercent) {
        Context appCtx = context != null ? context : lastAppContext;
        int cur = VoiceSettings.getTtsSpeechRatePercent(appCtx);
        int target = TtsSpeedSheet.clampPercent(cur + deltaPercent);
        return setSpeedPercentAndRestart(appCtx, target);
    }

    /** Applies an exact playback speed percentage (50%..200%), updates the notification, and restarts. */
    public static int setSpeedPercentAndRestart(Context context, int percent) {
        rememberContext(context);
        int clamped = TtsSpeedSheet.clampPercent(percent);
        Context appCtx = context != null ? context : lastAppContext;
        if (appCtx != null) {
            VoiceSettings.setTtsSpeechRatePercent(appCtx, clamped);
        }
        restartFromCurrentChunk(appCtx);
        if (appCtx != null && isSpeaking()) {
            TtsNotificationHelper.showOrUpdate(appCtx, lastNotifChunk, lastNotifTotal);
        }
        return clamped;
    }

    private static void rememberContext(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        lastAppContext = app != null ? app : context;
    }

    private static void notifyPlaybackUi(boolean active, int currentChunkOneBased, int totalChunks) {
        Context ctx = lastAppContext;
        if (ctx == null) return;
        if (active) {
            lastNotifChunk = Math.max(1, currentChunkOneBased);
            lastNotifTotal = Math.max(1, totalChunks);
            TtsNotificationHelper.showOrUpdate(ctx, currentChunkOneBased, totalChunks);
        } else {
            TtsNotificationHelper.cancel(ctx);
        }
        TtsQuickTileService.requestSync(ctx);
    }

    /** Synthesizes the given text via the active TTS engine to .m4a AAC and shares it. */
    public static boolean exportAndShareAudio(Context context, String rawText) {
        if (context == null) return false;
        rememberContext(context);
        Context appCtx = context.getApplicationContext();
        if (appCtx == null) appCtx = context;

        String prepared = prepareTextForSpeech(appCtx, rawText);
        if (prepared.isEmpty()) {
            showToast(appCtx, TtsI18n.tr("Нет текста для создания аудио", "No text to export as audio"));
            return false;
        }

        if (shouldUseBuiltinSilero(appCtx)) {
            List<String> chunks = splitIntoChunks(prepared, MAX_CHUNK_CHARS);
            if (chunks.isEmpty()) return false;
            if (!SileroTtsEngine.isInstalled(appCtx)) {
                showToast(appCtx, TtsI18n.tr(
                        "Скачайте RuVoice (Silero v5) в Gboard ASR → Студия озвучки (TTS)",
                        "Download RuVoice (Silero v5) in Gboard ASR → TTS Studio"));
                return false;
            }
            showToast(appCtx, TtsI18n.tr("Генерация аудио (.m4a)\u2026", "Generating audio (.m4a)\u2026"));
            final Context exportCtx = appCtx;
            SileroTtsEngine.exportChunksToM4aAsync(exportCtx, chunks, () -> showToast(exportCtx, TtsI18n.tr(
                    "Не удалось создать аудио (.m4a)",
                    "Failed to generate audio (.m4a)")));
            return true;
        }

        if (shouldUseBuiltinSherpa(appCtx)) {
            List<String> chunks = splitIntoChunks(prepared, MAX_CHUNK_CHARS);
            if (chunks.isEmpty()) return false;
            if (!SherpaTtsEngine.hasAnyInstalledVoice(appCtx)) {
                showToast(appCtx, TtsI18n.tr(
                        "Скачайте встроенный голос в Gboard ASR → Студия озвучки (TTS)",
                        "Download a built-in voice in Gboard ASR → TTS Studio"));
                return false;
            }
            showToast(appCtx, TtsI18n.tr("Генерация аудио (.m4a)\u2026", "Generating audio (.m4a)\u2026"));
            final Context exportCtx = appCtx;
            SherpaTtsEngine.exportChunksToM4aAsync(exportCtx, chunks, () -> showToast(exportCtx, TtsI18n.tr(
                    "Не удалось создать аудио (.m4a)",
                    "Failed to generate audio (.m4a)")));
            return true;
        }

        String mode = normalizeEngineMode(VoiceSettings.getTtsEngine(appCtx));
        boolean hasMyTts = isMyTtsInstalled(appCtx);
        if (ENGINE_MYTTS.equals(mode) && !hasMyTts) {
            showToast(appCtx, "MyTTS не установлен \u2014 выберите другой движок");
            return false;
        }

        String targetEngine = resolveTargetEnginePackage(mode, hasMyTts);
        if (targetEngine != null && !isPackageInstalled(appCtx, targetEngine)) {
            targetEngine = null;
        }
        String targetKey = targetEngine != null ? targetEngine : "";
        boolean allowFallback = ENGINE_AUTO.equals(mode) && targetEngine != null;

        List<String> chunks = splitIntoChunks(prepared, MAX_CHUNK_CHARS);
        if (chunks.isEmpty()) return false;

        showToast(appCtx, "Генерация аудио (.m4a)\u2026");
        ExportJob job = new ExportJob(appCtx, chunks);

        synchronized (LOCK) {
            if (tts != null && boundEngineKey != null && !boundEngineKey.equals(targetKey)) {
                shutdownLocked();
            }
            if (isInitStalledLocked()) {
                Log.w(TAG, "TTS init timed out for engine=" + boundEngineKey + ", resetting");
                shutdownLocked();
            }
            if (tts != null && ttsReady) {
                startExportJobLocked(job);
                return true;
            }
            pendingExport = job;
            allowFallbackOnError = allowFallback;
            if (!ttsInitializing) {
                initLocked(appCtx, targetEngine);
            }
            return true;
        }
    }

    private static String prepareTextForSpeech(Context appCtx, String rawText) {
        String s = sanitizeText(rawText);
        if (s.isEmpty()) return "";
        if (VoiceSettings.isTtsSmartClean(appCtx)) {
            s = TtsTextCleaner.cleanForSpeech(s);
        }
        return sanitizeText(s);
    }

    public static void stop() {
        SileroTtsEngine.stop();
        SherpaTtsEngine.stop();
        synchronized (LOCK) {
            pendingText = null;
            speaking = false;
            lastSpeakStartMs = 0L;
            activeChunks = Collections.emptyList();
            activeChunkIndex = 0;
            utteranceChunkIndex.clear();
            lastUtteranceId = null;
            if (tts != null) {
                try {
                    tts.stop();
                } catch (Throwable ignored) {
                }
            }
        }
        TtsMiniPlayer.hide();
        notifyPlaybackUi(false, 0, 0);
    }

    public static void shutdown() {
        SileroTtsEngine.shutdown();
        SherpaTtsEngine.shutdown();
        synchronized (LOCK) {
            shutdownLocked();
        }
        TtsMiniPlayer.hide();
        notifyPlaybackUi(false, 0, 0);
    }

    private static void shutdownLocked() {
        pendingText = null;
        pendingExport = null;
        activeExport = null;
        pendingVoiceCallbacks.clear();
        speaking = false;
        lastSpeakStartMs = 0L;
        activeChunks = Collections.emptyList();
        activeChunkIndex = 0;
        utteranceChunkIndex.clear();
        lastUtteranceId = null;
        ttsReady = false;
        ttsInitializing = false;
        ttsInitStartedMs = 0L;
        boundEngineKey = null;
        appliedVoiceName = null;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Throwable ignored) {
            }
            try {
                tts.shutdown();
            } catch (Throwable ignored) {
            }
            tts = null;
        }
    }

    private static boolean isInitStalledLocked() {
        return ttsInitializing
                && ttsInitStartedMs > 0L
                && (SystemClock.uptimeMillis() - ttsInitStartedMs) > INIT_TIMEOUT_MS;
    }

    private static void initLocked(Context appCtx, String enginePackage) {
        ttsInitializing = true;
        ttsInitStartedMs = SystemClock.uptimeMillis();
        ttsReady = false;
        appliedVoiceName = null;
        boundEngineKey = enginePackage != null ? enginePackage : "";
        final String requestedKey = boundEngineKey;
        final TextToSpeech.OnInitListener listener = status -> onTtsInit(appCtx, requestedKey, status);
        try {
            if (enginePackage != null && !enginePackage.isEmpty()) {
                tts = new TextToSpeech(appCtx, listener, enginePackage);
            } else {
                tts = new TextToSpeech(appCtx, listener);
            }
        } catch (Throwable t) {
            Log.e(TAG, "Failed to initialize TextToSpeech (" + requestedKey + ")", t);
            tts = null;
            ttsInitializing = false;
            ttsReady = false;
            if (allowFallbackOnError && !requestedKey.isEmpty()) {
                allowFallbackOnError = false;
                initLocked(appCtx, null);
            } else {
                pendingText = null;
                pendingExport = null;
                flushVoiceCallbacksLocked(Collections.emptyList());
                showToast(appCtx, "Ошибка запуска TTS");
            }
        }
    }

    private static void onTtsInit(Context appCtx, String requestedKey, int status) {
        synchronized (LOCK) {
            if (!requestedKey.equals(boundEngineKey) || tts == null) {
                return;
            }
            ttsInitializing = false;
            Log.i(TAG, "onTtsInit engine=" + requestedKey + " status=" + status);
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true;
                attachProgressListenerLocked(tts);
                if (!pendingVoiceCallbacks.isEmpty()) {
                    List<VoiceEntry> voices = snapshotVoicesLocked();
                    flushVoiceCallbacksLocked(voices);
                }
                ExportJob exp = pendingExport;
                pendingExport = null;
                if (exp != null) {
                    startExportJobLocked(exp);
                    return;
                }
                String textToSpeak = pendingText;
                pendingText = null;
                if (textToSpeak != null && !textToSpeak.isEmpty()) {
                    speakChunksLocked(appCtx, splitIntoChunks(textToSpeak, MAX_CHUNK_CHARS), 0, false);
                }
                return;
            }
            Log.w(TAG, "TTS init failed for engine=" + requestedKey + " status=" + status);
            String savedPending = pendingText;
            ExportJob savedExport = pendingExport;
            List<VoicesCallback> savedVoiceCbs = new ArrayList<>(pendingVoiceCallbacks);
            pendingVoiceCallbacks.clear();
            boolean fallback = allowFallbackOnError && !requestedKey.isEmpty();
            shutdownLocked();
            if (fallback) {
                pendingText = savedPending;
                pendingExport = savedExport;
                pendingVoiceCallbacks.addAll(savedVoiceCbs);
                allowFallbackOnError = false;
                initLocked(appCtx, null);
                return;
            }
            for (VoicesCallback cb : savedVoiceCbs) {
                postMain(() -> cb.onVoicesLoaded(Collections.emptyList()));
            }
        }
        showToast(appCtx, "Не удалось подключиться к TTS-движку");
    }

    private static void flushVoiceCallbacksLocked(List<VoiceEntry> voices) {
        if (pendingVoiceCallbacks.isEmpty()) return;
        List<VoicesCallback> copy = new ArrayList<>(pendingVoiceCallbacks);
        pendingVoiceCallbacks.clear();
        for (VoicesCallback cb : copy) {
            postMain(() -> cb.onVoicesLoaded(voices));
        }
    }

    private static void startExportJobLocked(ExportJob job) {
        if (tts == null || !ttsReady || job == null) return;
        activeExport = job;
        applySpeechParamsLocked(job.appCtx);
        enqueueNextExportChunkLocked(job);
    }

    private static void enqueueNextExportChunkLocked(ExportJob job) {
        if (tts == null || !ttsReady || job == null) return;
        if (job.nextIndex >= job.chunks.size()) {
            activeExport = null;
            finalizeExportAsync(job);
            return;
        }
        try {
            File dir = TtsAudioProvider.getExportDir(job.appCtx);
            File wav = new File(dir, "tmp_tts_" + System.currentTimeMillis() + "_" + job.nextIndex + ".wav");
            job.wavFiles.add(wav);
            String uid = "gb_exp_" + UUID.randomUUID();
            job.activeUtteranceId = uid;
            String chunk = job.chunks.get(job.nextIndex);
            job.nextIndex++;
            Bundle params = new Bundle();
            params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, uid);
            int rc = tts.synthesizeToFile(chunk, params, wav, uid);
            if (rc != TextToSpeech.SUCCESS) {
                activeExport = null;
                cleanupTempWavs(job.wavFiles);
                showToast(job.appCtx, "Движок не поддержал экспорт в файл");
            }
        } catch (Throwable t) {
            Log.e(TAG, "enqueueNextExportChunkLocked failed", t);
            activeExport = null;
            cleanupTempWavs(job.wavFiles);
            showToast(job.appCtx, "Ошибка экспорта аудио");
        }
    }

    private static void finalizeExportAsync(ExportJob job) {
        new Thread(() -> {
            File dir = TtsAudioProvider.getExportDir(job.appCtx);
            String baseName = "voice_" + (System.currentTimeMillis() / 1000L);
            File outM4a = new File(dir, baseName + ".m4a");
            boolean encoded = TtsAudioExporter.encodeWavsToM4a(job.wavFiles, outM4a);
            final File shareTarget;
            if (encoded) {
                cleanupTempWavs(job.wavFiles);
                shareTarget = outM4a;
            } else if (!job.wavFiles.isEmpty() && job.wavFiles.get(0).exists() && job.wavFiles.get(0).length() > 44) {
                File fallbackWav = new File(dir, baseName + ".wav");
                if (job.wavFiles.get(0).renameTo(fallbackWav)) {
                    shareTarget = fallbackWav;
                } else {
                    shareTarget = job.wavFiles.get(0);
                }
                for (int i = 1; i < job.wavFiles.size(); i++) {
                    job.wavFiles.get(i).delete();
                }
            } else {
                cleanupTempWavs(job.wavFiles);
                shareTarget = null;
            }
            postMain(() -> {
                if (shareTarget == null || !TtsAudioExporter.shareAudioFile(job.appCtx, shareTarget)) {
                    showToast(job.appCtx, "Не удалось сохранить или отправить аудио");
                }
            });
        }, "GboardTtsExport").start();
    }

    private static void cleanupTempWavs(List<File> files) {
        if (files == null) return;
        for (File f : files) {
            if (f != null && f.exists()) f.delete();
        }
    }

    private static void attachProgressListenerLocked(TextToSpeech engine) {
        try {
            engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String utteranceId) {
                    synchronized (LOCK) {
                        if (activeExport != null && utteranceId != null
                                && utteranceId.equals(activeExport.activeUtteranceId)) {
                            return;
                        }
                        speaking = true;
                        Integer idx = utteranceChunkIndex.get(utteranceId);
                        if (idx != null) {
                            activeChunkIndex = idx;
                            InputMethodService ims = VoiceRuntime.getActiveIms();
                            if (ims != null) {
                                TtsMiniPlayer.showOrUpdate(ims, idx + 1, activeChunks.size());
                            }
                            notifyPlaybackUi(true, idx + 1, activeChunks.size());
                        }
                    }
                }

                @Override
                public void onDone(String utteranceId) {
                    synchronized (LOCK) {
                        if (activeExport != null && utteranceId != null
                                && utteranceId.equals(activeExport.activeUtteranceId)) {
                            enqueueNextExportChunkLocked(activeExport);
                            return;
                        }
                        if (utteranceId == null || utteranceId.equals(lastUtteranceId)) {
                            speaking = false;
                            TtsMiniPlayer.hide();
                            notifyPlaybackUi(false, 0, 0);
                        }
                    }
                }

                @Override
                @SuppressWarnings("deprecation")
                public void onError(String utteranceId) {
                    handleUtteranceError(utteranceId, -1);
                }

                @Override
                public void onError(String utteranceId, int errorCode) {
                    handleUtteranceError(utteranceId, errorCode);
                }

                @Override
                public void onStop(String utteranceId, boolean interrupted) {
                    synchronized (LOCK) {
                        if (activeExport != null && utteranceId != null
                                && utteranceId.equals(activeExport.activeUtteranceId)) {
                            cleanupTempWavs(activeExport.wavFiles);
                            activeExport = null;
                            return;
                        }
                        speaking = false;
                        TtsMiniPlayer.hide();
                        notifyPlaybackUi(false, 0, 0);
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void handleUtteranceError(String utteranceId, int errorCode) {
        ExportJob failedExport = null;
        String eng;
        Context appCtx;
        synchronized (LOCK) {
            eng = boundEngineKey;
            appCtx = lastAppContext;
            if (activeExport != null && utteranceId != null
                    && utteranceId.equals(activeExport.activeUtteranceId)) {
                failedExport = activeExport;
                activeExport = null;
            } else {
                speaking = false;
                TtsMiniPlayer.hide();
                notifyPlaybackUi(false, 0, 0);
            }
        }
        Log.w(TAG, "TTS utterance error engine=" + eng + " code=" + errorCode);
        if (failedExport != null) {
            cleanupTempWavs(failedExport.wavFiles);
            showToast(failedExport.appCtx, "Ошибка синтеза аудиофайла");
        } else if (appCtx != null) {
            String msg = errorCode == TextToSpeech.ERROR_NOT_INSTALLED_YET
                    ? "Голос не готов \u2014 проверьте модель в MyTTS или смените движок"
                    : ("Ошибка озвучки (" + errorCode + ")");
            showToast(appCtx, msg);
        }
    }

    public static Locale detectLocaleForText(String text) {
        if (text != null && !text.isEmpty()) {
            int cyrillic = 0;
            int latin = 0;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c >= '\u0400' && c <= '\u04FF') {
                    cyrillic++;
                } else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                    latin++;
                }
            }
            if (cyrillic > 0 && cyrillic >= latin) {
                return new Locale("ru", "RU");
            }
            if (latin > 0 && latin > cyrillic) {
                return Locale.US;
            }
        }
        return Locale.getDefault();
    }

    private static void applySpeechParamsLocked(Context appCtx) {
        if (tts == null || !ttsReady || appCtx == null) return;
        try {
            tts.setSpeechRate(VoiceSettings.getTtsSpeechRate(appCtx));
            tts.setPitch(VoiceSettings.getTtsPitch(appCtx));
        } catch (Throwable ignored) {
        }
        String desiredVoice = VoiceSettings.getTtsVoice(appCtx);
        if (desiredVoice != null && !desiredVoice.isEmpty()) {
            if (!desiredVoice.equals(appliedVoiceName)) {
                try {
                    Set<Voice> voices = tts.getVoices();
                    if (voices != null) {
                        for (Voice v : voices) {
                            if (v != null && desiredVoice.equals(v.getName())) {
                                tts.setVoice(v);
                                appliedVoiceName = desiredVoice;
                                break;
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        } else if (appliedVoiceName != null) {
            try {
                Voice def = tts.getDefaultVoice();
                if (def != null) tts.setVoice(def);
            } catch (Throwable ignored) {
            }
            appliedVoiceName = null;
        }
    }

    private static boolean speakChunksLocked(Context appCtx, List<String> chunks, int startIndex) {
        return speakChunksLocked(appCtx, chunks, startIndex, true);
    }

    private static boolean speakChunksLocked(Context appCtx, List<String> chunks, int startIndex, boolean allowRebind) {
        if (tts == null || !ttsReady || chunks == null || chunks.isEmpty()) return false;
        try {
            applySpeechParamsLocked(appCtx);
            activeChunks = chunks;
            activeChunkIndex = Math.max(0, Math.min(startIndex, chunks.size() - 1));
            if (VoiceSettings.getTtsVoice(appCtx).isEmpty()) {
                try {
                    Locale lang = detectLocaleForText(chunks.get(activeChunkIndex));
                    int langRc = tts.setLanguage(lang);
                    Log.i(TAG, "setLanguage(" + lang + ") rc=" + langRc);
                } catch (Throwable ignored) {
                }
            }
            utteranceChunkIndex.clear();
            lastUtteranceId = null;

            boolean ok = false;
            for (int i = activeChunkIndex; i < chunks.size(); i++) {
                String utteranceId = "gb_tts_" + UUID.randomUUID();
                utteranceChunkIndex.put(utteranceId, i);
                lastUtteranceId = utteranceId;
                Bundle params = new Bundle();
                params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId);
                int queueMode = (i == activeChunkIndex) ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
                int rc = tts.speak(chunks.get(i), queueMode, params, utteranceId);
                if (i == activeChunkIndex) {
                    Log.i(TAG, "speak engine=" + boundEngineKey + " chunks=" + chunks.size() + " rc=" + rc);
                }
                if (rc == TextToSpeech.SUCCESS) {
                    ok = true;
                } else if (i == activeChunkIndex) {
                    if (allowRebind) {
                        String retryEngine = boundEngineKey;
                        StringBuilder retryText = new StringBuilder();
                        for (int j = activeChunkIndex; j < chunks.size(); j++) {
                            if (retryText.length() > 0) retryText.append(' ');
                            retryText.append(chunks.get(j));
                        }
                        Log.w(TAG, "tts.speak failed rc=" + rc + ", rebinding engine=" + retryEngine);
                        shutdownLocked();
                        pendingText = retryText.toString();
                        initLocked(appCtx, (retryEngine != null && !retryEngine.isEmpty()) ? retryEngine : null);
                        return true;
                    }
                    speaking = false;
                    TtsMiniPlayer.hide();
                    notifyPlaybackUi(false, 0, 0);
                    showToast(appCtx, "Не удалось озвучить текст");
                    return false;
                }
            }
            if (ok) {
                speaking = true;
                lastSpeakStartMs = SystemClock.uptimeMillis();
                InputMethodService ims = VoiceRuntime.getActiveIms();
                if (ims != null) {
                    TtsMiniPlayer.showOrUpdate(ims, activeChunkIndex + 1, chunks.size());
                }
                notifyPlaybackUi(true, activeChunkIndex + 1, chunks.size());
            }
            return ok;
        } catch (Throwable t) {
            speaking = false;
            TtsMiniPlayer.hide();
            notifyPlaybackUi(false, 0, 0);
            Log.e(TAG, "TTS speak failed", t);
            return false;
        }
    }

    /** Splits long text on sentence/word boundaries into <=maxLen chunks. */
    public static List<String> splitIntoChunks(String text, int maxLen) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String clean = text.trim();
        if (clean.isEmpty()) return out;
        int limit = Math.max(64, maxLen);
        int pos = 0;
        int len = clean.length();
        while (pos < len) {
            while (pos < len && Character.isWhitespace(clean.charAt(pos))) pos++;
            if (pos >= len) break;
            if (len - pos <= limit) {
                out.add(clean.substring(pos).trim());
                break;
            }
            int end = pos + limit;
            int splitAt = -1;
            int minSentence = pos + (limit / 2);
            for (int i = end - 1; i >= minSentence; i--) {
                char c = clean.charAt(i);
                if (c == '\n' || c == '.' || c == '!' || c == '?') {
                    splitAt = i + 1;
                    break;
                }
            }
            if (splitAt < 0) {
                for (int i = end - 1; i >= minSentence; i--) {
                    if (Character.isWhitespace(clean.charAt(i))) {
                        splitAt = i;
                        break;
                    }
                }
            }
            if (splitAt <= pos) splitAt = end;
            String part = clean.substring(pos, splitAt).trim();
            if (!part.isEmpty()) out.add(part);
            pos = splitAt;
        }
        return out;
    }

    /** Priority: 1) Selected text 2) Field text 3) Clipboard text. */
    public static String extractTextToSpeak(InputMethodService ims) {
        if (ims == null) return null;
        InputConnection ic = ims.getCurrentInputConnection();
        String selected = null;
        String fieldText = null;
        if (ic != null) {
            try {
                CharSequence sel = ic.getSelectedText(0);
                if (sel != null) selected = sel.toString();
            } catch (Throwable ignored) {
            }
            if (selected != null && !selected.trim().isEmpty()
                    && !VoiceSettings.TTS_EXPAND_EXACT.equals(VoiceSettings.getTtsSelectionExpand(ims))) {
                try {
                    CharSequence after = ic.getTextAfterCursor(8192, 0);
                    selected = expandSelectionInField(
                            selected, after != null ? after.toString() : "",
                            VoiceSettings.getTtsSelectionExpand(ims));
                } catch (Throwable ignored) {
                }
            }
            try {
                ExtractedText et = ic.getExtractedText(new ExtractedTextRequest(), 0);
                if (et != null && et.text != null) {
                    fieldText = et.text.toString();
                }
            } catch (Throwable ignored) {
            }
            if (fieldText == null || fieldText.trim().isEmpty()) {
                try {
                    CharSequence before = ic.getTextBeforeCursor(2048, 0);
                    CharSequence after = ic.getTextAfterCursor(2048, 0);
                    StringBuilder sb = new StringBuilder();
                    if (before != null) sb.append(before);
                    if (after != null) sb.append(after);
                    if (sb.length() > 0) fieldText = sb.toString();
                } catch (Throwable ignored) {
                }
            }
        }
        String clipboardText = readClipboardText(ims);
        return pickBestText(selected, fieldText, clipboardText);
    }

    public static String pickBestText(String selected, String fieldText, String clipboardText) {
        String s = sanitizeText(selected);
        if (!s.isEmpty()) return s;
        String f = sanitizeText(fieldText);
        if (!f.isEmpty()) return f;
        String c = sanitizeText(clipboardText);
        return c.isEmpty() ? null : c;
    }

    /**
     * Expands a short selection inside an editable field using {@code textAfterCursor}:
     * {@code paragraph} appends up to the next newline, {@code screen} appends the rest of the field,
     * and {@code exact} keeps only the selected fragment.
     */
    public static String expandSelectionInField(String selected, String textAfterCursor, String expandMode) {
        if (selected == null) return "";
        if (VoiceSettings.TTS_EXPAND_EXACT.equals(expandMode)) return selected;
        if (textAfterCursor == null || textAfterCursor.isEmpty()) return selected;
        if (VoiceSettings.TTS_EXPAND_SCREEN.equals(expandMode)) {
            return selected + textAfterCursor;
        }
        int nl = textAfterCursor.indexOf('\n');
        String restOfLine = nl >= 0 ? textAfterCursor.substring(0, nl) : textAfterCursor;
        return selected + restOfLine;
    }

    public static String sanitizeText(String text) {
        if (text == null) return "";
        String trimmed = text.trim();
        if (trimmed.length() > MAX_TOTAL_CHARS) {
            trimmed = trimmed.substring(0, MAX_TOTAL_CHARS);
        }
        return trimmed;
    }

    public static String extractWordFromContext(String selected, String beforeCursor, String afterCursor) {
        if (selected != null) {
            String trimmed = selected.trim();
            if (!trimmed.isEmpty()) {
                int end = 0;
                while (end < trimmed.length() && isWordChar(trimmed.charAt(end))) end++;
                if (end > 0) return trimmed.substring(0, end);
                return trimmed.split("\\s+")[0];
            }
        }
        String b = beforeCursor != null ? beforeCursor : "";
        String a = afterCursor != null ? afterCursor : "";
        int start = b.length();
        while (start > 0 && isWordChar(b.charAt(start - 1))) {
            start--;
        }
        int end = 0;
        while (end < a.length() && isWordChar(a.charAt(end))) {
            end++;
        }
        String word = b.substring(start) + a.substring(0, end);
        return word.trim();
    }

    private static boolean isWordChar(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '-' || ch == '\'' || ch == '\u0301';
    }

    public static String readClipboardText(Context ctx) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence cs = clip.getItemAt(0).coerceToText(ctx);
            return cs != null ? cs.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Intent buildPickVoiceIntent() {
        return new Intent(ACTION_PICK_VOICE)
                .setPackage(MYTTS_PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    public static Intent buildAddStressIntent(String word) {
        Intent intent = new Intent(ACTION_ADD_STRESS)
                .setPackage(MYTTS_PACKAGE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (word != null && !word.trim().isEmpty()) {
            intent.putExtra(EXTRA_WORD, word.trim());
        }
        return intent;
    }

    public static boolean openMyTtsPickVoiceDialog(Context context) {
        if (context == null) return false;
        if (!isMyTtsInstalled(context)) {
            showToast(context, "Установите MyTTS для выбора его голосов");
            return false;
        }
        try {
            context.startActivity(buildPickVoiceIntent());
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to open MyTTS PickVoiceActivity", t);
            showToast(context, "Не удалось открыть выбор голоса MyTTS");
            return false;
        }
    }

    public static boolean openAddStress(Context context, String word) {
        if (context == null) return false;
        if (!isMyTtsInstalled(context)) {
            showToast(context, "Установите MyTTS для словаря ударений");
            return false;
        }
        String cleanWord = extractWordFromContext(word, "", "");
        if (cleanWord.isEmpty()) {
            showToast(context, "Введите одно слово без пробелов");
            return false;
        }
        try {
            context.startActivity(buildAddStressIntent(cleanWord));
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to open MyTTS AddStressActivity", t);
            showToast(context, "Не удалось открыть ударения MyTTS");
            return false;
        }
    }

    public static boolean openMyTtsApp(Context context) {
        if (context == null) return false;
        if (!isMyTtsInstalled(context)) {
            showToast(context, "Приложение MyTTS не установлено");
            return false;
        }
        try {
            PackageManager pm = context.getPackageManager();
            Intent intent = pm != null ? pm.getLaunchIntentForPackage(MYTTS_PACKAGE) : null;
            if (intent == null) {
                intent = new Intent(Intent.ACTION_MAIN);
                intent.setComponent(new ComponentName(MYTTS_PACKAGE, MYTTS_SETUP_ACTIVITY));
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to open MyTTS app", t);
            showToast(context, "Не удалось открыть MyTTS");
            return false;
        }
    }

    private static void showToast(Context ctx, String msg) {
        if (ctx == null || msg == null) return;
        Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        postMain(() -> {
            try {
                Toast.makeText(app, msg, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }
}
