package dev.electroundead.gboardvoice.tts;

import dev.electroundead.gboardvoice.VoiceI18n;

/** Minimal RU/EN localization helper shared by built-in TTS engines and screens. */
final class TtsI18n {
    private TtsI18n() {}

    static boolean isRussian() {
        return VoiceI18n.isRussian();
    }

    static String tr(String ru, String en) {
        return VoiceI18n.tr(ru, en);
    }

    static String tr(String ru, String en, String ignoredEs) {
        return VoiceI18n.tr(ru, en);
    }
}
