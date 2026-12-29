package dev.jason.gboardpatches.extension.textshortcuts;

import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import dev.jason.gboardpatches.extension.R;
import dev.jason.gboardpatches.extension.settings.GboardSettingsText;

/**
 * Zero-Activity, zero-flicker in-IME overlay for quickly adding a Text Shortcut directly above
 * the active keyboard. Attaches a non-focusable {@link PopupWindow} to the IME decor window so
 * host-app focus never changes (no {@code onWindowHidden}/{@code onWindowShown} blink), and
 * routes Gboard key events into the active card field while visible.
 */
public final class GboardTextShortcutsQuickAddOverlay {
    private static final int MIN_AVAILABLE_HEIGHT_DP = 260;
    private static final int CODE_GBOARD_DELETE = -10000;
    private static final int CODE_GBOARD_COMMIT_TEXT = -10009;
    private static final int CODE_GBOARD_EMOJI = -10027;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static volatile boolean active;
    private static PopupWindow activePopup;
    private static EditText activeShortcutInput;
    private static EditText activePhraseInput;
    private static EditText focusedField;
    private static boolean darkMode;

    private GboardTextShortcutsQuickAddOverlay() {
    }

    public static boolean isActive() {
        return active && activePopup != null && activePopup.isShowing();
    }

    /**
     * Shows the in-IME quick-add card above the keyboard. Returns {@code true} if shown (or
     * toggled closed), or {@code false} when the IME window does not have enough vertical space
     * above the keyboard (caller should fall back to {@link GboardTextShortcutsQuickAddActivity}).
     */
    public static boolean showOrToggle(InputMethodService service) {
        if (service == null) {
            return false;
        }
        if (isActive()) {
            dismissIfShowing();
            return true;
        }
        try {
            Window imeWindow = service.getWindow() != null ? service.getWindow().getWindow() : null;
            View decorView = imeWindow != null ? imeWindow.getDecorView() : null;
            if (decorView == null || decorView.getWindowToken() == null) {
                return false;
            }
            int availableHeight = resolveHeightAboveKeyboard(service, decorView);
            if (availableHeight < dp(service, MIN_AVAILABLE_HEIGHT_DP)) {
                return false;
            }
            showPopup(service, decorView, availableHeight);
            return true;
        } catch (Throwable ignored) {
            dismissIfShowing();
            return false;
        }
    }

    public static void dismissIfShowing() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN_HANDLER.post(GboardTextShortcutsQuickAddOverlay::dismissIfShowing);
            return;
        }
        active = false;
        PopupWindow popup = activePopup;
        activePopup = null;
        activeShortcutInput = null;
        activePhraseInput = null;
        focusedField = null;
        if (popup != null) {
            try {
                if (popup.isShowing()) {
                    popup.dismiss();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Routes Gboard key events into the currently active field of the quick-add card while it is
     * visible. Layout/modifier keys (Shift, ?123, Globe, language switch) return {@code false} so
     * Gboard updates the keyboard normally.
     */
    public static boolean maybeHandleInputEvent(
            String actionTypeName,
            String payloadText,
            String pressText,
            int selectedCode) {
        if (!isActive()) {
            return false;
        }
        if (isLayoutOrModifierKey(selectedCode)) {
            return false;
        }
        boolean isBackspace = isBackspaceCode(selectedCode);
        if (isBackspace) {
            if ("PRESS".equals(actionTypeName)
                    || "LONG_PRESS".equals(actionTypeName)
                    || "REPEAT".equals(actionTypeName)
                    || actionTypeName == null) {
                MAIN_HANDLER.post(GboardTextShortcutsQuickAddOverlay::applyBackspace);
            }
            return true;
        }
        if (!"PRESS".equals(actionTypeName)
                && !"LONG_PRESS".equals(actionTypeName)
                && !"SLIDE_UP".equals(actionTypeName)
                && !"SLIDE_DOWN".equals(actionTypeName)
                && !"SLIDE_LEFT".equals(actionTypeName)
                && !"SLIDE_RIGHT".equals(actionTypeName)
                && actionTypeName != null) {
            // Non-press lifecycle actions (DOWN/UP) are ignored without leaking to the host app.
            return false;
        }
        String resolvedText = resolveTypedText(payloadText, pressText, selectedCode);
        if (resolvedText == null) {
            return false;
        }
        if ("\n".equals(resolvedText)) {
            MAIN_HANDLER.post(GboardTextShortcutsQuickAddOverlay::applyEnter);
            return true;
        }
        if (" ".equals(resolvedText)) {
            MAIN_HANDLER.post(GboardTextShortcutsQuickAddOverlay::applySpace);
            return true;
        }
        final String toInsert = resolvedText;
        MAIN_HANDLER.post(() -> insertText(toInsert));
        return true;
    }

    static boolean isLayoutOrModifierKey(int selectedCode) {
        if (selectedCode < 0) {
            return selectedCode != CODE_GBOARD_DELETE
                    && selectedCode != CODE_GBOARD_COMMIT_TEXT
                    && selectedCode != CODE_GBOARD_EMOJI;
        }
        switch (selectedCode) {
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
            case KeyEvent.KEYCODE_CAPS_LOCK:
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
            case KeyEvent.KEYCODE_CTRL_LEFT:
            case KeyEvent.KEYCODE_CTRL_RIGHT:
            case KeyEvent.KEYCODE_META_LEFT:
            case KeyEvent.KEYCODE_META_RIGHT:
            case KeyEvent.KEYCODE_LANGUAGE_SWITCH:
            case KeyEvent.KEYCODE_SYM:
            case KeyEvent.KEYCODE_SWITCH_CHARSET:
            case KeyEvent.KEYCODE_BACK:
                return true;
            default:
                return false;
        }
    }

    static boolean isBackspaceCode(int selectedCode) {
        return selectedCode == KeyEvent.KEYCODE_DEL || selectedCode == CODE_GBOARD_DELETE;
    }

    static String resolveTypedText(String payloadText, String pressText, int selectedCode) {
        if (selectedCode == KeyEvent.KEYCODE_ENTER || selectedCode == '\n') {
            return "\n";
        }
        if (selectedCode == KeyEvent.KEYCODE_SPACE || selectedCode == ' ') {
            return " ";
        }
        if (payloadText != null && !payloadText.isEmpty()) {
            return payloadText;
        }
        if (pressText != null && !pressText.isEmpty()) {
            return pressText;
        }
        if (selectedCode >= 32 && selectedCode <= 0x10FFFF && Character.isValidCodePoint(selectedCode)) {
            return new String(Character.toChars(selectedCode));
        }
        return null;
    }

    private static void applyBackspace() {
        EditText target = focusedField;
        if (target == null) {
            return;
        }
        Editable editable = target.getText();
        if (editable == null || editable.length() == 0) {
            return;
        }
        int start = Math.max(0, target.getSelectionStart());
        int end = Math.max(0, target.getSelectionEnd());
        if (start != end) {
            int lo = Math.min(start, end);
            int hi = Math.max(start, end);
            editable.delete(lo, hi);
            target.setSelection(lo);
        } else if (start > 0) {
            int prev = Character.offsetByCodePoints(editable, start, -1);
            editable.delete(prev, start);
            target.setSelection(prev);
        }
    }

    private static void applyEnter() {
        if (focusedField == activeShortcutInput && activePhraseInput != null) {
            setFocusedField(activePhraseInput);
            return;
        }
        insertText("\n");
    }

    private static void applySpace() {
        if (focusedField == activeShortcutInput) {
            Editable current = activeShortcutInput.getText();
            if (current != null && current.length() > 0 && activePhraseInput != null) {
                setFocusedField(activePhraseInput);
            }
            return;
        }
        insertText(" ");
    }

    private static void insertText(String text) {
        EditText target = focusedField;
        if (target == null || text == null || text.isEmpty()) {
            return;
        }
        if (target == activeShortcutInput) {
            // Shortcuts cannot contain whitespace.
            text = text.replaceAll("\\s+", "");
            if (text.isEmpty()) {
                return;
            }
        }
        Editable editable = target.getText();
        if (editable == null) {
            return;
        }
        int start = target.getSelectionStart();
        int end = target.getSelectionEnd();
        if (start < 0 || end < 0) {
            start = editable.length();
            end = editable.length();
        }
        int lo = Math.min(start, end);
        int hi = Math.max(start, end);
        editable.replace(lo, hi, text);
        target.setSelection(Math.min(editable.length(), lo + text.length()));
    }

    private static void showPopup(
            InputMethodService service, View decorView, int availableHeight) {
        darkMode = (service.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        int surfaceBg = darkMode ? Color.parseColor("#1D1F25") : Color.parseColor("#FFFFFF");
        int surfaceStroke = darkMode ? Color.parseColor("#2EFFFFFF") : Color.parseColor("#1A000000");
        int textPrimary = darkMode ? Color.parseColor("#F1F3F4") : Color.parseColor("#191C20");
        int textSecondary = darkMode ? Color.parseColor("#B0B6C2") : Color.parseColor("#5A6270");
        int hintColor = darkMode ? Color.parseColor("#8890A0") : Color.parseColor("#7D8696");
        int tonalBg = darkMode ? Color.parseColor("#263244") : Color.parseColor("#E4EBF7");
        int tonalFg = darkMode ? Color.parseColor("#EDF1F7") : Color.parseColor("#141820");
        int tonalStroke = darkMode ? Color.parseColor("#3B4C66") : Color.parseColor("#C7D6EE");
        int cancelBg = darkMode ? Color.parseColor("#C62828") : Color.parseColor("#D93025");
        int saveBg = darkMode ? Color.parseColor("#2979FF") : Color.parseColor("#0A66FF");
        int rippleColor = darkMode ? Color.parseColor("#3DFFFFFF") : Color.parseColor("#26000000");
        int scrimColor = darkMode ? 0x88000000 : 0x5C000000;

        int statusBarHeight = resolveStatusBarHeight(service);
        int sidePad = dp(service, 20);
        int topPad = statusBarHeight + dp(service, 12);
        int bottomPad = dp(service, 12);

        FrameLayout scrim = new FrameLayout(service);
        scrim.setBackgroundColor(scrimColor);
        scrim.setPadding(sidePad, topPad, sidePad, bottomPad);
        scrim.setOnClickListener(v -> dismissIfShowing());

        LinearLayout card = new LinearLayout(service);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        card.setFocusable(false);
        int cardPad = dp(service, 20);
        card.setPadding(cardPad, dp(service, 16), cardPad, dp(service, 16));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(surfaceBg);
        cardBg.setCornerRadius(dp(service, 26));
        cardBg.setStroke(dp(service, 1), surfaceStroke);
        card.setBackground(cardBg);
        card.setElevation(dp(service, 12));

        TextView titleView = new TextView(service);
        titleView.setText(text(service, R.string.gboard_text_shortcuts_add_title));
        titleView.setTextColor(textPrimary);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.5f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.bottomMargin = dp(service, 12);
        card.addView(titleView, titleLp);

        ScrollView scroll = new ScrollView(service);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout form = new LinearLayout(service);
        form.setOrientation(LinearLayout.VERTICAL);

        TextView shortcutLabel = new TextView(service);
        shortcutLabel.setText(text(service, R.string.gboard_text_shortcuts_field_shortcut));
        shortcutLabel.setTextColor(textSecondary);
        shortcutLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        LinearLayout.LayoutParams sLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLabelLp.bottomMargin = dp(service, 6);
        form.addView(shortcutLabel, sLabelLp);

        EditText shortcutInput = createField(
                service,
                text(service, R.string.gboard_text_shortcuts_field_shortcut_hint),
                textPrimary,
                hintColor,
                true);
        form.addView(shortcutInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView phraseLabel = new TextView(service);
        phraseLabel.setText(text(service, R.string.gboard_text_shortcuts_field_phrase));
        phraseLabel.setTextColor(textSecondary);
        phraseLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        LinearLayout.LayoutParams pLabelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLabelLp.topMargin = dp(service, 10);
        pLabelLp.bottomMargin = dp(service, 6);
        form.addView(phraseLabel, pLabelLp);

        EditText phraseInput = createField(
                service,
                text(service, R.string.gboard_text_shortcuts_field_phrase_hint),
                textPrimary,
                hintColor,
                false);
        form.addView(phraseInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        int gap = dp(service, 10);

        LinearLayout utilityRow = new LinearLayout(service);
        utilityRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams utilityRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        utilityRowLp.topMargin = dp(service, 12);

        Button viewAllBtn = createPillButton(
                service,
                text(service, R.string.gboard_text_shortcuts_view_all),
                tonalBg, tonalFg, tonalStroke, rippleColor, 40);
        viewAllBtn.setOnClickListener(v -> {
            dismissIfShowing();
            GboardTextShortcutsRuntime.openFullSettings(service);
        });
        LinearLayout.LayoutParams viewAllLp = new LinearLayout.LayoutParams(0, dp(service, 40), 1f);
        viewAllLp.rightMargin = gap;
        utilityRow.addView(viewAllBtn, viewAllLp);

        Button pasteBtn = createPillButton(
                service,
                text(service, R.string.gboard_text_shortcuts_from_clipboard),
                tonalBg, tonalFg, tonalStroke, rippleColor, 40);
        pasteBtn.setOnClickListener(v -> {
            try {
                ClipboardManager cm =
                        (ClipboardManager) service.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                        && cm.getPrimaryClip().getItemCount() > 0) {
                    CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(service);
                    if (clip != null && clip.length() > 0) {
                        phraseInput.setText(clip);
                        phraseInput.setSelection(clip.length());
                        setFocusedField(phraseInput);
                    }
                }
            } catch (Throwable ignored) {
            }
        });
        utilityRow.addView(pasteBtn, new LinearLayout.LayoutParams(0, dp(service, 40), 1f));
        form.addView(utilityRow, utilityRowLp);

        LinearLayout primaryRow = new LinearLayout(service);
        primaryRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams primaryRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        primaryRowLp.topMargin = dp(service, 10);

        Button cancelBtn = createPillButton(
                service,
                text(service, R.string.gboard_patches_dialog_cancel),
                cancelBg, Color.WHITE, 0, rippleColor, 44);
        cancelBtn.setOnClickListener(v -> dismissIfShowing());
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, dp(service, 44), 1f);
        cancelLp.rightMargin = gap;
        primaryRow.addView(cancelBtn, cancelLp);

        Button saveBtn = createPillButton(
                service,
                text(service, R.string.gboard_text_shortcuts_save),
                saveBg, Color.WHITE, 0, rippleColor, 44);
        saveBtn.setOnClickListener(v -> {
            String s = shortcutInput.getText() == null
                    ? ""
                    : shortcutInput.getText().toString().trim();
            String p = phraseInput.getText() == null ? "" : phraseInput.getText().toString();
            if (!GboardTextShortcutsSettings.isValidShortcut(s)
                    || !GboardTextShortcutsSettings.isValidPhrase(p)) {
                Toast.makeText(
                        service,
                        text(service, R.string.gboard_text_shortcuts_invalid),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            GboardTextShortcutsSettings.upsertEntry(service, null, s, p);
            dismissIfShowing();
        });
        primaryRow.addView(saveBtn, new LinearLayout.LayoutParams(0, dp(service, 44), 1f));
        form.addView(primaryRow, primaryRowLp);

        scroll.addView(form);
        card.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        scrim.addView(card, cardLp);

        PopupWindow popup = new PopupWindow(
                scrim,
                ViewGroup.LayoutParams.MATCH_PARENT,
                availableHeight,
                false);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(false);
        popup.setClippingEnabled(false);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setAnimationStyle(0);
        popup.setOnDismissListener(() -> {
            if (activePopup == popup) {
                active = false;
                activePopup = null;
                activeShortcutInput = null;
                activePhraseInput = null;
                focusedField = null;
            }
        });

        activeShortcutInput = shortcutInput;
        activePhraseInput = phraseInput;
        setFocusedField(shortcutInput);

        shortcutInput.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                setFocusedField(shortcutInput);
            }
            return false;
        });
        phraseInput.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                setFocusedField(phraseInput);
            }
            return false;
        });
        shortcutInput.setOnClickListener(v -> setFocusedField(shortcutInput));
        phraseInput.setOnClickListener(v -> setFocusedField(phraseInput));

        activePopup = popup;
        active = true;

        scrim.setAlpha(0f);
        card.setScaleX(0.96f);
        card.setScaleY(0.96f);
        popup.showAtLocation(decorView, Gravity.TOP | Gravity.START, 0, 0);
        scrim.animate()
                .alpha(1f)
                .setDuration(140L)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(160L)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private static EditText createField(
            Context ctx, String hint, int textColor, int hintColor, boolean singleLine) {
        EditText input = new EditText(ctx);
        if (singleLine) {
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        } else {
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setMinLines(2);
            input.setMaxLines(4);
            input.setGravity(Gravity.TOP | Gravity.START);
        }
        input.setHint(hint);
        input.setTextColor(textColor);
        input.setHintTextColor(hintColor);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        input.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            input.setShowSoftInputOnFocus(false);
        }
        input.setCursorVisible(true);
        return input;
    }

    private static void setFocusedField(EditText field) {
        focusedField = field;
        styleFieldBorder(activeShortcutInput, field == activeShortcutInput);
        styleFieldBorder(activePhraseInput, field == activePhraseInput);
        if (field != null) {
            field.requestFocus();
            Editable text = field.getText();
            if (text != null && field.getSelectionStart() < 0) {
                field.setSelection(text.length());
            }
        }
    }

    private static void styleFieldBorder(EditText input, boolean activeField) {
        if (input == null) {
            return;
        }
        Context ctx = input.getContext();
        int bg = darkMode ? Color.parseColor("#272B34") : Color.parseColor("#F2F4F8");
        int stroke = activeField
                ? (darkMode ? Color.parseColor("#4B8BF5") : Color.parseColor("#0A66FF"))
                : (darkMode ? Color.parseColor("#3B4150") : Color.parseColor("#D5DCE6"));
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(bg);
        drawable.setCornerRadius(dp(ctx, 14));
        drawable.setStroke(dp(ctx, activeField ? 2 : 1), stroke);
        input.setBackground(drawable);
    }

    private static int resolveHeightAboveKeyboard(InputMethodService service, View decorView) {
        int screenHeight = service.getResources().getDisplayMetrics().heightPixels;
        View inputArea = service.getWindow() != null
                ? service.getWindow().findViewById(android.R.id.inputArea)
                : null;
        if (inputArea != null && inputArea.getVisibility() == View.VISIBLE
                && inputArea.getHeight() > 0) {
            int[] loc = new int[2];
            inputArea.getLocationOnScreen(loc);
            if (loc[1] > 0 && loc[1] < screenHeight) {
                return loc[1];
            }
            int byHeight = screenHeight - inputArea.getHeight();
            if (byHeight > 0) {
                return byHeight;
            }
        }
        int decorHeight = decorView.getHeight();
        if (decorHeight > 0 && decorHeight < screenHeight) {
            return screenHeight - decorHeight;
        }
        return 0;
    }

    private static int resolveStatusBarHeight(Context ctx) {
        int resId = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return resId > 0 ? ctx.getResources().getDimensionPixelSize(resId) : dp(ctx, 28);
    }

    private static Button createPillButton(
            Context ctx,
            String label,
            int bgColor,
            int fgColor,
            int strokeColor,
            int rippleColor,
            int heightDp) {
        Button button = new Button(ctx);
        button.setText(label);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(fgColor);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0);
        button.setStateListAnimator(null);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(bgColor);
        if (strokeColor != 0) {
            shape.setStroke(Math.max(1, dp(ctx, 1)), strokeColor);
        }
        shape.setCornerRadius(dp(ctx, Math.max(12, heightDp / 2)));
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(rippleColor), shape, shape));
        return button;
    }

    private static String text(Context ctx, int resId) {
        return GboardSettingsText.get(ctx, resId);
    }

    private static int dp(Context ctx, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()));
    }
}
