package dev.jason.gboardpatches.extension.textshortcuts;

import android.view.KeyEvent;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
public final class GboardTextShortcutsQuickAddOverlayTest {

    public interface FakeObfuscatedKeyboard {
        void a(long stateMask, boolean enabled);
        long b();
    }

    public interface UnrelatedLongInterface {
        long timestamp();
    }

    public static final class FakeLatinPrimeKeyboard
            implements FakeObfuscatedKeyboard, UnrelatedLongInterface {
        long stateBits = 1L;

        @Override
        public void a(long stateMask, boolean enabled) {
            if (enabled) {
                stateBits |= stateMask;
            } else {
                stateBits &= ~stateMask;
            }
        }

        @Override
        public long b() {
            return stateBits;
        }

        @Override
        public long timestamp() {
            return 999L;
        }
    }

    @Test public void layoutAndModifierKeysPassThroughToGboard() {
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(
                KeyEvent.KEYCODE_SHIFT_LEFT));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(
                KeyEvent.KEYCODE_LANGUAGE_SWITCH));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(-10002));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(-10004));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(-10011));

        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(-10000));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(-10009));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(-10027));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(-10043));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(
                KeyEvent.KEYCODE_DEL));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(
                KeyEvent.KEYCODE_SPACE));

        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isTypingNegativeCode(-10043, null));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isTypingNegativeCode(-10043, "DECODE"));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isTypingNegativeCode(-10009, "COMMIT"));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isTypingNegativeCode(-10099, "DECODE"));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isTypingNegativeCode(-10004, "DECODE"));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isTypingNegativeCode(-10011, "COMMIT"));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isTypingNegativeCode(-10002, null));
    }

    @Test public void backspaceAndTypedTextResolveCorrectly() {
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isBackspaceCode(KeyEvent.KEYCODE_DEL));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isBackspaceCode(-10000));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isBackspaceCode(KeyEvent.KEYCODE_SPACE));

        Assert.assertEquals("\n",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText(null, null, KeyEvent.KEYCODE_ENTER));
        Assert.assertEquals(" ",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText(null, null, KeyEvent.KEYCODE_SPACE));
        Assert.assertEquals("А",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText("А", "а", 1040));
        Assert.assertEquals("/",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText("/", null, 47));
        Assert.assertEquals("x",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText(null, "x", 120));
        // Explicit text payload must win over colliding Android KeyEvent constants.
        Assert.assertEquals("B",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText("B", "b", 'B'));
        Assert.assertEquals("C",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText("C", "c", 'C'));
        Assert.assertEquals(">",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText(">", ".", '>'));
        Assert.assertEquals("s",
                GboardTextShortcutsQuickAddOverlay.resolveTypedText("s", "s", 's'));
    }

    @Test public void shiftStateTransitionsAndCaseConversionWorkForRuAndEn() {
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isShiftKeyCode(
                KeyEvent.KEYCODE_SHIFT_LEFT));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isShiftKeyCode(
                KeyEvent.KEYCODE_SHIFT_RIGHT));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.isShiftKeyCode(
                KeyEvent.KEYCODE_CAPS_LOCK));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isShiftKeyCode(
                KeyEvent.KEYCODE_SPACE));

        // OFF -> ONCE on single tap
        Assert.assertEquals(
                GboardTextShortcutsQuickAddOverlay.SHIFT_ONCE,
                GboardTextShortcutsQuickAddOverlay.nextShiftStateOnKey(
                        GboardTextShortcutsQuickAddOverlay.SHIFT_OFF,
                        KeyEvent.KEYCODE_SHIFT_LEFT,
                        "PRESS",
                        1000L));
        // ONCE -> OFF on slow second tap
        Assert.assertEquals(
                GboardTextShortcutsQuickAddOverlay.SHIFT_OFF,
                GboardTextShortcutsQuickAddOverlay.nextShiftStateOnKey(
                        GboardTextShortcutsQuickAddOverlay.SHIFT_ONCE,
                        KeyEvent.KEYCODE_SHIFT_LEFT,
                        "PRESS",
                        800L));
        // ONCE -> LOCK on quick double-tap
        Assert.assertEquals(
                GboardTextShortcutsQuickAddOverlay.SHIFT_LOCK,
                GboardTextShortcutsQuickAddOverlay.nextShiftStateOnKey(
                        GboardTextShortcutsQuickAddOverlay.SHIFT_ONCE,
                        KeyEvent.KEYCODE_SHIFT_LEFT,
                        "PRESS",
                        250L));
        // Explicit DOUBLE_TAP action -> LOCK
        Assert.assertEquals(
                GboardTextShortcutsQuickAddOverlay.SHIFT_LOCK,
                GboardTextShortcutsQuickAddOverlay.nextShiftStateOnKey(
                        GboardTextShortcutsQuickAddOverlay.SHIFT_OFF,
                        KeyEvent.KEYCODE_SHIFT_LEFT,
                        "DOUBLE_TAP",
                        1000L));
        // LOCK -> OFF on next Shift tap
        Assert.assertEquals(
                GboardTextShortcutsQuickAddOverlay.SHIFT_OFF,
                GboardTextShortcutsQuickAddOverlay.nextShiftStateOnKey(
                        GboardTextShortcutsQuickAddOverlay.SHIFT_LOCK,
                        KeyEvent.KEYCODE_SHIFT_LEFT,
                        "PRESS",
                        200L));
        // Caps Lock toggles OFF <-> LOCK
        Assert.assertEquals(
                GboardTextShortcutsQuickAddOverlay.SHIFT_LOCK,
                GboardTextShortcutsQuickAddOverlay.nextShiftStateOnKey(
                        GboardTextShortcutsQuickAddOverlay.SHIFT_OFF,
                        KeyEvent.KEYCODE_CAPS_LOCK,
                        "PRESS",
                        1000L));
        Assert.assertEquals(
                GboardTextShortcutsQuickAddOverlay.SHIFT_OFF,
                GboardTextShortcutsQuickAddOverlay.nextShiftStateOnKey(
                        GboardTextShortcutsQuickAddOverlay.SHIFT_LOCK,
                        KeyEvent.KEYCODE_CAPS_LOCK,
                        "PRESS",
                        1000L));

        Locale ru = new Locale("ru", "RU");
        Assert.assertEquals("а", GboardTextShortcutsQuickAddOverlay.applyShiftCase(
                "А", GboardTextShortcutsQuickAddOverlay.SHIFT_OFF, ru));
        Assert.assertEquals("А", GboardTextShortcutsQuickAddOverlay.applyShiftCase(
                "а", GboardTextShortcutsQuickAddOverlay.SHIFT_ONCE, ru));
        Assert.assertEquals("Ё", GboardTextShortcutsQuickAddOverlay.applyShiftCase(
                "ё", GboardTextShortcutsQuickAddOverlay.SHIFT_LOCK, ru));
        Assert.assertEquals("q", GboardTextShortcutsQuickAddOverlay.applyShiftCase(
                "Q", GboardTextShortcutsQuickAddOverlay.SHIFT_OFF, Locale.US));
        Assert.assertEquals("123!", GboardTextShortcutsQuickAddOverlay.applyShiftCase(
                "123!", GboardTextShortcutsQuickAddOverlay.SHIFT_ONCE, Locale.US));
    }

    @Test public void autoCapRulesMatchSentenceAndLineBoundaries() {
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("", 0));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("hello", 0));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Привет\n", 7));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Привет. ", 8));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Да!  ", 5));
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Как? ", 5));

        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Привет", 6));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Привет ", 7));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Привет, ", 8));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.shouldAutoCapText("Привет.", 7));
    }

    @Test public void obfuscatedKeyboardStateMethodsResolveOnPreferredInterface() {
        FakeLatinPrimeKeyboard fakeKeyboard = new FakeLatinPrimeKeyboard();
        Assert.assertTrue(GboardTextShortcutsQuickAddOverlay.ensureKeyboardStateMethods(fakeKeyboard));
        GboardTextShortcutsQuickAddOverlay.onActiveKeyboardReady("prime", fakeKeyboard);
    }

    @Test public void computeOverlayGeometryHandlesFullscreenGboardImeWindow() {
        // Reproduces Samsung One UI Android 16 IME window:
        // VRI[InputMethod] frame=[0,81][1080,2340], inputArea=[0,81][1080,2340],
        // .keyboard-base-area.keyboard-outline top=1392.
        GboardTextShortcutsQuickAddOverlay.OverlayGeometry geometry =
                GboardTextShortcutsQuickAddOverlay.computeOverlayGeometry(
                        2340,   // screenHeight
                        81,     // topFrameOffset (status bar)
                        1392,   // baseAreaTop (.keyboard-base-area.keyboard-outline)
                        1392,   // headerTop (keyboard_header_view_holder)
                        -1,     // softKeyboardTop
                        81,     // inputAreaTop (spans full IME window!)
                        2259,   // inputAreaHeight
                        2259,   // decorHeight
                        210);   // fullSpanTolerancePx (~80dp)
        Assert.assertEquals(1311, geometry.popupHeight);
        Assert.assertEquals(81, geometry.topFrameOffset);
        Assert.assertEquals(1392, geometry.keyboardScreenTop);
        Assert.assertEquals("keyboard-base-area", geometry.source);
    }

    @Test public void computeOverlayGeometryRespectsSecondToolbarAboveBaseArea() {
        GboardTextShortcutsQuickAddOverlay.OverlayGeometry geometry =
                GboardTextShortcutsQuickAddOverlay.computeOverlayGeometry(
                        2340,
                        81,
                        1392,   // baseAreaTop
                        1277,   // header/keyboardHolder top with second toolbar above header
                        -1,
                        81,
                        2259,
                        2259,
                        210);
        Assert.assertEquals(1196, geometry.popupHeight);
        Assert.assertEquals(1277, geometry.keyboardScreenTop);
        Assert.assertEquals("keyboard-holder", geometry.source);
    }

    @Test public void computeOverlayGeometryIgnoresFullWindowInputAreaWhenNoKeyboardViewFound() {
        GboardTextShortcutsQuickAddOverlay.OverlayGeometry geometry =
                GboardTextShortcutsQuickAddOverlay.computeOverlayGeometry(
                        2340,
                        81,
                        -1,
                        -1,
                        -1,
                        81,     // inputAreaTop == status bar, NOT keyboard top
                        2259,
                        2259,
                        210);
        Assert.assertEquals(0, geometry.popupHeight);
        Assert.assertEquals("none", geometry.source);
    }

    @Test public void computeOverlayGeometrySupportsCompactImeWindowFallback() {
        GboardTextShortcutsQuickAddOverlay.OverlayGeometry geometry =
                GboardTextShortcutsQuickAddOverlay.computeOverlayGeometry(
                        2340,
                        81,
                        -1,
                        -1,
                        -1,
                        1392,   // compact IME window where inputArea starts at keyboard top
                        948,
                        948,
                        210);
        Assert.assertEquals(1311, geometry.popupHeight);
        Assert.assertEquals("inputArea-top", geometry.source);
    }
}
