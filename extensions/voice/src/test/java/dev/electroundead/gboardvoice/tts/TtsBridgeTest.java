package dev.electroundead.gboardvoice.tts;

import android.text.InputType;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class TtsBridgeTest {

    @Test
    public void textCleanerStripsUrlsMarkdownAndEmojiWithFallback() {
        assertEquals(
                "Смотри сайт и текст",
                TtsTextCleaner.cleanForSpeech("Смотри [сайт](https://example.com) и **текст** 🚀")
        );
        assertEquals(
                "Первый пункт",
                TtsTextCleaner.cleanForSpeech("- Первый `пункт` https://foo.bar/baz")
        );
        assertEquals(
                "https://only-url.example",
                TtsTextCleaner.cleanForSpeech("  https://only-url.example  ")
        );
        assertEquals("", TtsTextCleaner.cleanForSpeech("   "));
        assertEquals("", TtsTextCleaner.cleanForSpeech(null));
    }

    @Test
    public void engineModeNormalizationAndResolutionWork() {
        assertEquals(TtsBridge.ENGINE_AUTO, TtsBridge.normalizeEngineMode(null));
        assertEquals(TtsBridge.ENGINE_AUTO, TtsBridge.normalizeEngineMode("invalid"));
        assertEquals(TtsBridge.ENGINE_MYTTS, TtsBridge.normalizeEngineMode(" mytts "));
        assertEquals(TtsBridge.ENGINE_SYSTEM, TtsBridge.normalizeEngineMode("system"));
        assertEquals("com.google.android.tts", TtsBridge.normalizeEngineMode("com.google.android.tts"));

        assertEquals(TtsBridge.MYTTS_PACKAGE,
                TtsBridge.resolveTargetEnginePackage(TtsBridge.ENGINE_AUTO, true));
        assertNull(TtsBridge.resolveTargetEnginePackage(TtsBridge.ENGINE_AUTO, false));
        assertNull(TtsBridge.resolveTargetEnginePackage(TtsBridge.ENGINE_SYSTEM, true));
        assertEquals("com.google.android.tts",
                TtsBridge.resolveTargetEnginePackage("com.google.android.tts", true));
    }

    @Test
    public void splitIntoChunksRespectsSentenceAndWordBoundaries() {
        String text = "Первое предложение здесь довольно длинное. Второе предложение тоже здесь написано! И третье финальное.";
        List<String> chunks = TtsBridge.splitIntoChunks(text, 70);
        assertTrue(chunks.size() >= 2);
        for (String chunk : chunks) {
            assertFalse(chunk.isEmpty());
            assertTrue("Chunk exceeds limit: " + chunk.length(), chunk.length() <= 70);
        }
        assertTrue(TtsBridge.splitIntoChunks("   ", 100).isEmpty());
    }

    @Test
    public void pickBestTextWordExtractionAndPasswordGuardWork() {
        assertEquals("выбрано", TtsBridge.pickBestText("  выбрано  ", "поле", "буфер"));
        assertEquals("поле", TtsBridge.pickBestText("  ", "поле", "буфер"));
        assertEquals("буфер", TtsBridge.pickBestText(null, "", "буфер"));
        assertNull(TtsBridge.pickBestText(null, " ", " "));

        assertEquals("привет-мир",
                TtsBridge.extractWordFromContext(null, "сказал прив", "ет-мир сегодня"));
        assertEquals("слово",
                TtsBridge.extractWordFromContext("  слово второе ", "abc", "def"));

        assertTrue(TtsBridge.isPasswordInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
        assertFalse(TtsBridge.isPasswordInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
    }

    @Test
    public void miniPlayerSpeedStepsAndNotificationTitleWork() {
        assertEquals(125, TtsMiniPlayer.nextSpeedPercent(100));
        assertEquals(75, TtsMiniPlayer.nextSpeedPercent(200));
        assertEquals("1.0\u00d7", TtsMiniPlayer.formatSpeedLabel(100));
        assertEquals("1.25\u00d7", TtsMiniPlayer.formatSpeedLabel(125));
        assertEquals("Озвучка \u00b7 MyTTS (2/5)",
                TtsNotificationHelper.buildTitle("MyTTS", 2, 5));
        assertEquals("Озвучка \u00b7 Google TTS",
                TtsNotificationHelper.buildTitle("Google TTS", 1, 1));
    }

    @Test
    public void speedSheetClampsAndMapsSeekBarProgress() {
        assertEquals(50, TtsSpeedSheet.clampPercent(10));
        assertEquals(200, TtsSpeedSheet.clampPercent(300));
        assertEquals(125, TtsSpeedSheet.clampPercent(124));
        assertEquals(10, TtsSpeedSheet.percentToProgress(100));
        assertEquals(100, TtsSpeedSheet.progressToPercent(10));
        assertEquals(135, TtsSpeedSheet.progressToPercent(TtsSpeedSheet.percentToProgress(135)));
    }

    @Test
    public void detectLocaleForTextRecognizesCyrillicAndLatin() {
        assertEquals("ru", TtsBridge.detectLocaleForText("Привет! Это тест").getLanguage());
        assertEquals("en", TtsBridge.detectLocaleForText("Hello world test").getLanguage());
        assertEquals("ru", TtsBridge.detectLocaleForText("Привет world мир").getLanguage());
    }

    @Test
    public void selfDefaultEngineGuardAndAsyncShutdownHandleNullSafely() {
        assertFalse(TtsBridge.isSelfSystemDefaultEngine(null));
        TtsBridge.shutdownAsync();

        assertTrue(TtsBridge.isHiddenSiblingTtsPackage("com.touchtype.swiftkey.beta.modded", "gboardasr.pkg"));
        assertTrue(TtsBridge.isHiddenSiblingTtsPackage("com.touchtype.swiftkey", "gboardasr.pkg"));
        assertTrue(TtsBridge.isHiddenSiblingTtsPackage("gboardasr.tinyasr.com.google.android.inputmethod.latin", "gboardasr.pkg"));
        assertTrue(TtsBridge.isHiddenSiblingTtsPackage("gboardsamsung.com.google.android.inputmethod.latin", "gboardasr.pkg"));
        assertFalse(TtsBridge.isHiddenSiblingTtsPackage("com.andreykamd.mykeyboard.tts", "gboardasr.pkg"));
        assertFalse(TtsBridge.isHiddenSiblingTtsPackage("com.google.android.tts", "gboardasr.pkg"));
    }
}
