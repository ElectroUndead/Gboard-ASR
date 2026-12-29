package dev.jason.gboardpatches.extension.textshortcuts;

import android.view.KeyEvent;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
public final class GboardTextShortcutsQuickAddOverlayTest {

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
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(
                KeyEvent.KEYCODE_DEL));
        Assert.assertFalse(GboardTextShortcutsQuickAddOverlay.isLayoutOrModifierKey(
                KeyEvent.KEYCODE_SPACE));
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
    }
}
