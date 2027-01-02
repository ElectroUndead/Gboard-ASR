package dev.electroundead.gboardvoice;

import java.util.Locale;

/** Minimal RU/EN localization helper shared by Gboard ASR settings and TTS screens. */
public final class VoiceI18n {
    private VoiceI18n() {}

    public static boolean isRussian() {
        try {
            Locale loc = Locale.getDefault();
            return loc != null && "ru".equalsIgnoreCase(loc.getLanguage());
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static String tr(String ru, String en) {
        return isRussian() ? ru : en;
    }
}
