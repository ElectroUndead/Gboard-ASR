package dev.electroundead.gboardvoice;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public final class VoiceSettingsActivity extends Activity {
    private static final int REQ_EXPORT_JSON = 201;
    private static final int REQ_IMPORT_JSON = 202;
    private static final int REQ_IMPORT_YDIC = 203;

    private static final String[][] PROVIDERS = {
            {VoiceSettings.PROVIDER_GIGAAM_DEV, "GigaAM-Dev (РѕС„Р»Р°Р№РЅ)"},
            {VoiceSettings.PROVIDER_ELEVENLABS, "ElevenLabs Scribe v2"},
            {VoiceSettings.PROVIDER_DEEPGRAM, "Deepgram Nova-3"},
            {VoiceSettings.PROVIDER_GROQ, "Groq Whisper v3 Turbo"},
            {VoiceSettings.PROVIDER_STOCK, "РЁС‚Р°С‚РЅС‹Р№ Gboard"}
    };

    // Adaptive DayNight palette matching GboardSamsung One UI / Material 3 style
    private boolean isDark;
    private int colorBg;
    private int colorCard;
    private int colorDivider;
    private int colorTextPrimary;
    private int colorTextSecondary;
    private int colorAccent;
    private int colorOk;
    private int colorWarn;
    private int colorRipple;
    private int colorBtnSecondary;

    private TextView providerValueView;
    private TextView variantValueView;
    private TextView modeValueView;
    private TextView historySummaryView;
    private TextView cloudSummaryView;
    private TextView modelStatusView;
    private TextView dictStatusView;
    private ProgressBar downloadProgress;
    private Button downloadBtn;
    private Button delBtn;
    private final AtomicBoolean downloadCancelled = new AtomicBoolean(false);
    private volatile boolean isDownloading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        initPalette();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(colorBg);
            getWindow().setNavigationBarColor(colorBg);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isDark) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        if (getIntent() != null && getIntent().getBooleanExtra("quick_menu", false)) {
            showQuickMenuDialog();
            return;
        }
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshProviderLabel();
        refreshVariantLabel();
        refreshModeLabel();
        refreshHistorySummary();
        refreshCloudSummary();
        refreshModelStatus();
        refreshDictStatus();
    }

    private void initPalette() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        isDark = (night == Configuration.UI_MODE_NIGHT_YES);
        if (isDark) {
            colorBg = Color.parseColor("#0B0D12");
            colorCard = Color.parseColor("#171A21");
            colorDivider = Color.parseColor("#252A34");
            colorTextPrimary = Color.parseColor("#F1F3F4");
            colorTextSecondary = Color.parseColor("#9AA0A6");
            colorAccent = Color.parseColor("#4C8DF6");
            colorOk = Color.parseColor("#81C995");
            colorWarn = Color.parseColor("#F28B82");
            colorRipple = Color.parseColor("#26FFFFFF");
            colorBtnSecondary = Color.parseColor("#2A2F3A");
        } else {
            colorBg = Color.parseColor("#F2F4F7");
            colorCard = Color.parseColor("#FFFFFF");
            colorDivider = Color.parseColor("#E6EAF0");
            colorTextPrimary = Color.parseColor("#111318");
            colorTextSecondary = Color.parseColor("#5F6368");
            colorAccent = Color.parseColor("#1A73E8");
            colorOk = Color.parseColor("#188038");
            colorWarn = Color.parseColor("#D93025");
            colorRipple = Color.parseColor("#1A000000");
            colorBtnSecondary = Color.parseColor("#E8ECEF");
        }
    }

    private void buildUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(colorBg);
        outer.setFitsSystemWindows(true);

        // Top App Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(12), dp(16), dp(8));

        TextView backBtn = new TextView(this);
        backBtn.setText("\u2190");
        backBtn.setTextColor(colorTextPrimary);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        backBtn.setGravity(Gravity.CENTER);
        backBtn.setMinimumWidth(dp(44));
        backBtn.setMinimumHeight(dp(44));
        backBtn.setBackground(makeRippleBg(Color.TRANSPARENT, dp(22)));
        backBtn.setOnClickListener(v -> finish());
        topBar.addView(backBtn);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setPadding(dp(8), 0, 0, 0);
        TextView title = new TextView(this);
        title.setText("GigaAM Рё РґРѕРїРѕР»РЅРµРЅРёСЏ");
        title.setTextColor(colorTextPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        TextView subtitle = new TextView(this);
        subtitle.setText("РћС„Р»Р°Р№РЅ-РіРѕР»РѕСЃ, РѕР±Р»Р°РєР°, СЃР»РѕРІР°СЂСЊ YDIC Рё Р±СѓС„РµСЂ РѕР±РјРµРЅР°");
        subtitle.setTextColor(colorTextSecondary);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleBox.addView(title);
        titleBox.addView(subtitle);
        topBar.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        outer.addView(topBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(4), dp(14), dp(32));
        scroll.addView(root);
        outer.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // === SECTION 1: Р“РћР›РћРЎРћР’РћР™ Р’Р’РћР” ===
        root.addView(makeGroupLabel("Р“РѕР»РѕСЃРѕРІРѕР№ РІРІРѕРґ"));
        LinearLayout voiceCard = makeGroupCard();

        providerValueView = addMenuRow(voiceCard, "РђРєС‚РёРІРЅС‹Р№ РґРІРёР¶РѕРє", "", this::showProviderDialog);
        addDivider(voiceCard);
        variantValueView = addMenuRow(voiceCard, "Р’Р°СЂРёР°РЅС‚ РјРѕРґРµР»Рё GigaAM-Dev", "", this::showVariantDialog);
        addDivider(voiceCard);
        modeValueView = addMenuRow(voiceCard, "Р РµР¶РёРј РґРёРєС‚РѕРІРєРё", "", this::showDictationModeDialog);
        addDivider(voiceCard);

        // Model status + progress + action buttons inside card
        LinearLayout modelBox = new LinearLayout(this);
        modelBox.setOrientation(LinearLayout.VERTICAL);
        modelBox.setPadding(dp(16), dp(12), dp(16), dp(14));

        modelStatusView = new TextView(this);
        modelStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        modelStatusView.setPadding(0, 0, 0, dp(8));
        modelBox.addView(modelStatusView);

        downloadProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        downloadProgress.setMax(100);
        downloadProgress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        progLp.bottomMargin = dp(8);
        modelBox.addView(downloadProgress, progLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        downloadBtn = makePillButton("РЎРєР°С‡Р°С‚СЊ РјРѕРґРµР»СЊ", true);
        downloadBtn.setOnClickListener(v -> onDownloadClicked());
        delBtn = makePillButton("РЈРґР°Р»РёС‚СЊ РјРѕРґРµР»СЊ", false);
        delBtn.setOnClickListener(v -> {
            VoiceModelManager.deleteAllModels(this);
            refreshModelStatus();
            Toast.makeText(this, "РњРѕРґРµР»Рё СѓРґР°Р»РµРЅС‹", Toast.LENGTH_SHORT).show();
        });
        btnRow.addView(downloadBtn, new LinearLayout.LayoutParams(0, dp(42), 1f));
        btnRow.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
        btnRow.addView(delBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(42)));
        modelBox.addView(btnRow);
        voiceCard.addView(modelBox);

        addDivider(voiceCard);
        addSwitchRow(
                voiceCard,
                "РћР±С‰Р°СЏ РїР°РїРєР° /sdcard/GigaAM",
                "Р¤Р°Р№Р» РјРѕРґРµР»Рё СЃРѕС…СЂР°РЅСЏРµС‚СЃСЏ РїСЂРё РїРµСЂРµСѓСЃС‚Р°РЅРѕРІРєРµ Gboard",
                VoiceSettings.isUseSharedFolder(this),
                checked -> {
                    VoiceSettings.setUseSharedFolder(this, checked);
                    if (checked && !VoiceModelManager.hasAllFilesAccess()) {
                        requestAllFilesAccess();
                    }
                    refreshModelStatus();
                });
        addDivider(voiceCard);
        addSwitchRow(
                voiceCard,
                "РљРѕРїРёСЂРѕРІР°С‚СЊ РЅР°РґРёРєС‚РѕРІР°РЅРЅРѕРµ РІ Р±СѓС„РµСЂ",
                "РђРІС‚РѕРјР°С‚РёС‡РµСЃРєРё РєРѕРїРёСЂРѕРІР°С‚СЊ РєР°Р¶РґСѓСЋ СЂР°СЃРїРѕР·РЅР°РЅРЅСѓСЋ С„СЂР°Р·Сѓ РІ Р±СѓС„РµСЂ РѕР±РјРµРЅР°",
                VoiceSettings.isCopyToClipboard(this),
                c -> VoiceSettings.setCopyToClipboard(this, c));
        addDivider(voiceCard);
        historySummaryView = addMenuRow(voiceCard, "РСЃС‚РѕСЂРёСЏ РґРёРєС‚РѕРІРѕРє", "", this::showHistoryDialog);
        root.addView(voiceCard);

        // === SECTION 2: РЈРџР РђР’Р›Р•РќРР• РЎ РљР›РђР’РРђРўРЈР Р« ===
        root.addView(makeGroupLabel("РЈРїСЂР°РІР»РµРЅРёРµ СЃ РєР»Р°РІРёР°С‚СѓСЂС‹"));
        LinearLayout spaceCard = makeGroupCard();
        addSwitchRow(
                spaceCard,
                "Р“РѕР»РѕСЃ РїРѕ РїСЂР°РІРѕР№ С‡Р°СЃС‚Рё РїСЂРѕР±РµР»Р°",
                "РЈРґРµСЂР¶РёРІР°Р№С‚Рµ РїСЂР°РІС‹Р№ РєСЂР°Р№ РїСЂРѕР±РµР»Р°, РїРѕРєР° РіРѕРІРѕСЂРёС‚Рµ; РѕС‚РїСѓСЃС‚РёР»Рё вЂ” С‚РµРєСЃС‚ РІСЃС‚Р°РІРёР»СЃСЏ",
                VoiceSettings.isSpacebarVoiceEnabled(this),
                c -> {
                    VoiceSettings.setSpacebarVoiceEnabled(this, c);
                    // Push-to-talk is the only spacebar mode now; no separate toggle.
                    VoiceSettings.setSpacebarHoldMode(this, true);
                });
        addDivider(spaceCard);
        addSwitchRow(
                spaceCard,
                "РЎРєСЂС‹С‚СЊ РјРёРєСЂРѕС„РѕРЅ РІ С€Р°РїРєРµ",
                "РЈР±РёСЂР°РµС‚ С€С‚Р°С‚РЅСѓСЋ РєРЅРѕРїРєСѓ РјРёРєСЂРѕС„РѕРЅР° СЃ РІРµСЂС…РЅРµР№ РїР°РЅРµР»Рё Gboard",
                VoiceSettings.isHideHeaderMic(this),
                c -> VoiceSettings.setHideHeaderMic(this, c));
        root.addView(spaceCard);

        // === SECTION 3: РћР‘Р›РђР§РќР«Р• РџР РћР’РђР™Р”Р•Р Р« ===
        root.addView(makeGroupLabel("РћР±Р»Р°С‡РЅС‹Рµ РїСЂРѕРІР°Р№РґРµСЂС‹"));
        LinearLayout cloudCard = makeGroupCard();
        cloudSummaryView = addMenuRow(
                cloudCard,
                "API-РєР»СЋС‡Рё (ElevenLabs, Deepgram, Groq)",
                "",
                this::showCloudKeysDialog);
        root.addView(cloudCard);

        // === SECTION 4: Р”РћРџРћР›РќР•РќРРЇ Р РЎР›РћР’РђР Р¬ ===
        root.addView(makeGroupLabel("Р”РѕРїРѕР»РЅРµРЅРёСЏ Рё СЃР»РѕРІР°СЂСЊ"));
        LinearLayout extrasCard = makeGroupCard();

        addSwitchRow(
                extrasCard,
                "Р’РЅРµС€РЅРёР№ РѕС„Р»Р°Р№РЅ-СЃР»РѕРІР°СЂСЊ (YDIC)",
                "РџРѕРґСЃРєР°Р·РєРё РїСЂРµС„РёРєСЃРѕРІ Рё СЃР»РµРґСѓСЋС‰РµРіРѕ СЃР»РѕРІР° РёР· С„Р°Р№Р»Р° .ydic",
                dev.electroundead.gboardvoice.yandexdict.GboardYandexDictSettings.isEnabled(this),
                c -> {
                    dev.electroundead.gboardvoice.yandexdict.GboardYandexDictSettings.setEnabled(this, c);
                    refreshDictStatus();
                });

        LinearLayout dictBox = new LinearLayout(this);
        dictBox.setOrientation(LinearLayout.VERTICAL);
        dictBox.setPadding(dp(16), 0, dp(16), dp(14));
        dictStatusView = new TextView(this);
        dictStatusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        dictStatusView.setPadding(0, 0, 0, dp(8));
        dictBox.addView(dictStatusView);

        LinearLayout dRow = new LinearLayout(this);
        dRow.setOrientation(LinearLayout.HORIZONTAL);
        Button pickDictBtn = makePillButton("Р’С‹Р±СЂР°С‚СЊ .ydic", true);
        pickDictBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_IMPORT_YDIC);
        });
        Button delDictBtn = makePillButton("РЈРґР°Р»РёС‚СЊ СЃР»РѕРІР°СЂСЊ", false);
        delDictBtn.setOnClickListener(v -> {
            boolean ok = dev.electroundead.gboardvoice.yandexdict.GboardYandexDictSettings.deleteDict(this);
            refreshDictStatus();
            Toast.makeText(this, ok ? "РЎР»РѕРІР°СЂСЊ СѓРґР°Р»С‘РЅ" : "РќРµ СѓРґР°Р»РѕСЃСЊ СѓРґР°Р»РёС‚СЊ С„Р°Р№Р» СЃР»РѕРІР°СЂСЏ",
                    Toast.LENGTH_SHORT).show();
        });
        dRow.addView(pickDictBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        dRow.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
        dRow.addView(delDictBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)));
        dictBox.addView(dRow);
        extrasCard.addView(dictBox);
        root.addView(extrasCard);

        // === SECTION 5: Р Р•Р—Р•Р Р’РќРђРЇ РљРћРџРРЇ ===
        root.addView(makeGroupLabel("Р РµР·РµСЂРІРЅР°СЏ РєРѕРїРёСЏ"));
        LinearLayout backupCard = makeGroupCard();
        addMenuRow(
                backupCard,
                "Р­РєСЃРїРѕСЂС‚ РЅР°СЃС‚СЂРѕРµРє (JSON)",
                "РЎРѕС…СЂР°РЅРёС‚СЊ РєРѕРЅС„РёРіСѓСЂР°С†РёСЋ РіРѕР»РѕСЃР° Рё РєР»СЋС‡РµР№ РІ С„Р°Р№Р»",
                () -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("application/json");
                    i.putExtra(Intent.EXTRA_TITLE, "gboard-voice-backup.json");
                    startActivityForResult(i, REQ_EXPORT_JSON);
                });
        addDivider(backupCard);
        addMenuRow(
                backupCard,
                "РРјРїРѕСЂС‚ РЅР°СЃС‚СЂРѕРµРє (JSON)",
                "Р’РѕСЃСЃС‚Р°РЅРѕРІРёС‚СЊ СЃРѕС…СЂР°РЅС‘РЅРЅСѓСЋ РєРѕРЅС„РёРіСѓСЂР°С†РёСЋ",
                () -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, REQ_IMPORT_JSON);
                });
        root.addView(backupCard);

        setContentView(outer);
        refreshProviderLabel();
        refreshVariantLabel();
        refreshModeLabel();
        refreshHistorySummary();
        refreshCloudSummary();
        refreshModelStatus();
        refreshDictStatus();
    }

    private void showProviderDialog() {
        String current = VoiceSettings.getProvider(this);
        String[] labels = new String[PROVIDERS.length];
        int checked = 0;
        for (int i = 0; i < PROVIDERS.length; i++) {
            labels[i] = PROVIDERS[i][1];
            if (PROVIDERS[i][0].equals(current)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("РђРєС‚РёРІРЅС‹Р№ РґРІРёР¶РѕРє")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    VoiceSettings.setProvider(this, PROVIDERS[which][0]);
                    refreshProviderLabel();
                    d.dismiss();
                })
                .setNegativeButton("РћС‚РјРµРЅР°", null)
                .show();
    }

    private void showVariantDialog() {
        String[] labels = {
                "GigaAM-Dev Q8_0 (СЂРµРєРѕРјРµРЅРґСѓРµРјР°СЏ, 255 РњР‘)",
                "GigaAM-Dev 10K Q8_0 (Р±РѕР»СЊС€Рµ IT-С‚РµСЂРјРёРЅРѕРІ)"
        };
        int checked = VoiceSettings.VARIANT_10K.equals(VoiceSettings.getModelVariant(this)) ? 1 : 0;
        new AlertDialog.Builder(this)
                .setTitle("Р’Р°СЂРёР°РЅС‚ РјРѕРґРµР»Рё GigaAM-Dev")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    VoiceSettings.setModelVariant(this, which == 1 ? VoiceSettings.VARIANT_10K : VoiceSettings.VARIANT_DEFAULT);
                    TranscribeNative.unload();
                    refreshVariantLabel();
                    refreshModelStatus();
                    d.dismiss();
                })
                .setNegativeButton("РћС‚РјРµРЅР°", null)
                .show();
    }

    private void showCloudKeysDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        EditText elKey = makeDialogSecretInput("ElevenLabs API Key", VoiceSettings.getElevenLabsKey(this));
        EditText dgKey = makeDialogSecretInput("Deepgram API Key", VoiceSettings.getDeepgramKey(this));
        EditText gqKey = makeDialogSecretInput("Groq API Key", VoiceSettings.getGroqKey(this));

        box.addView(makeDialogLabel("ElevenLabs (Scribe v2)"));
        box.addView(elKey);
        box.addView(makeDialogLabel("Deepgram (Nova-3)"));
        box.addView(dgKey);
        box.addView(makeDialogLabel("Groq (Whisper Large v3 Turbo)"));
        box.addView(gqKey);

        new AlertDialog.Builder(this)
                .setTitle("РћР±Р»Р°С‡РЅС‹Рµ API-РєР»СЋС‡Рё")
                .setView(box)
                .setPositiveButton("РЎРѕС…СЂР°РЅРёС‚СЊ", (d, w) -> {
                    VoiceSettings.setElevenLabsKey(this, elKey.getText().toString().trim());
                    VoiceSettings.setDeepgramKey(this, dgKey.getText().toString().trim());
                    VoiceSettings.setGroqKey(this, gqKey.getText().toString().trim());
                    refreshCloudSummary();
                    Toast.makeText(this, "РљР»СЋС‡Рё СЃРѕС…СЂР°РЅРµРЅС‹", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("РћС‚РјРµРЅР°", null)
                .show();
    }

    private void refreshProviderLabel() {
        if (providerValueView == null) return;
        String current = VoiceSettings.getProvider(this);
        for (String[] p : PROVIDERS) {
            if (p[0].equals(current)) {
                providerValueView.setText(p[1]);
                return;
            }
        }
        providerValueView.setText(current);
    }

    private void refreshVariantLabel() {
        if (variantValueView == null) return;
        boolean is10k = VoiceSettings.VARIANT_10K.equals(VoiceSettings.getModelVariant(this));
        variantValueView.setText(is10k ? "GigaAM-Dev 10K Q8_0" : "GigaAM-Dev Q8_0 (СЂРµРєРѕРјРµРЅРґСѓРµРјР°СЏ)");
    }

    private void showDictationModeDialog() {
        boolean stream = VoiceSettings.isStreamMode(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(8));

        TextView note = new TextView(this);
        note.setText("Р’ СЃС‚СЂРёРјРёРЅРіРµ С‚РµРєСЃС‚ РѕР±РЅРѕРІР»СЏРµС‚СЃСЏ РІРѕ РІСЂРµРјСЏ СЂРµС‡Рё РїСЂСЏРјРѕ РІ РѕРєРЅРµ РґРёРєС‚РѕРІРєРё Рё РІСЃС‚Р°РІР»СЏРµС‚СЃСЏ РІ РїРѕР»Рµ РїРѕ В«Р“РѕС‚РѕРІРѕВ». Р РµР¶РёРј СЌРєСЃРїРµСЂРёРјРµРЅС‚Р°Р»СЊРЅС‹Р№: РЅР° РґР»РёРЅРЅС‹С… С„СЂР°Р·Р°С… Рё СЃР»Р°Р±С‹С… С‚РµР»РµС„РѕРЅР°С… РІРѕР·РјРѕР¶РЅС‹ Р·Р°РґРµСЂР¶РєРё РёР»Рё РѕС€РёР±РєРё РЅР° СЃС‚С‹РєР°С….");
        note.setTextColor(colorTextSecondary);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setPadding(0, 0, 0, dp(12));
        box.addView(note);

        android.widget.RadioGroup group = new android.widget.RadioGroup(this);
        group.setOrientation(android.widget.RadioGroup.VERTICAL);

        android.widget.RadioButton rbModal = new android.widget.RadioButton(this);
        rbModal.setId(View.generateViewId());
        rbModal.setText("РњРѕРґР°Р»РєР° (СЂРµРєРѕРјРµРЅРґСѓРµС‚СЃСЏ)");
        rbModal.setTextColor(colorTextPrimary);
        rbModal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        rbModal.setPadding(dp(8), dp(10), dp(8), dp(10));
        rbModal.setButtonTintList(ColorStateList.valueOf(colorAccent));
        rbModal.setChecked(!stream);
        group.addView(rbModal);

        android.widget.RadioButton rbStream = new android.widget.RadioButton(this);
        rbStream.setId(View.generateViewId());
        rbStream.setText("РЎС‚СЂРёРјРёРЅРі (СЌРєСЃРїРµСЂРёРјРµРЅС‚Р°Р»СЊРЅРѕ)");
        rbStream.setTextColor(colorTextPrimary);
        rbStream.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        rbStream.setPadding(dp(8), dp(10), dp(8), dp(10));
        rbStream.setButtonTintList(ColorStateList.valueOf(colorAccent));
        rbStream.setChecked(stream);
        group.addView(rbStream);

        box.addView(group);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Р РµР¶РёРј РґРёРєС‚РѕРІРєРё")
                .setView(box)
                .setNegativeButton("РћС‚РјРµРЅР°", null)
                .create();

        rbModal.setOnClickListener(v -> {
            VoiceSettings.setDictationMode(this, VoiceSettings.DICTATION_MODE_MODAL);
            refreshModeLabel();
            dialog.dismiss();
        });
        rbStream.setOnClickListener(v -> {
            VoiceSettings.setDictationMode(this, VoiceSettings.DICTATION_MODE_STREAM);
            refreshModeLabel();
            dialog.dismiss();
        });

        dialog.show();
    }

    private void refreshModeLabel() {
        if (modeValueView == null) return;
        boolean stream = VoiceSettings.isStreamMode(this);
        modeValueView.setText(stream
                ? "РЎС‚СЂРёРјРёРЅРі (СЌРєСЃРїРµСЂРёРјРµРЅС‚Р°Р»СЊРЅРѕ) вЂў С‚РµРєСЃС‚ РІ РѕРєРЅРµ РІРѕ РІСЂРµРјСЏ СЂРµС‡Рё"
                : "РњРѕРґР°Р»РєР° (СЂРµРєРѕРјРµРЅРґСѓРµС‚СЃСЏ) вЂў РІСЃС‚Р°РІРєР° РїРѕ В«Р“РѕС‚РѕРІРѕВ»");
    }

    private void refreshHistorySummary() {
        if (historySummaryView == null) return;
        int count = VoiceSettings.getHistory(this).size();
        historySummaryView.setText(count == 0
                ? "РџРѕРєР° РїСѓСЃС‚Рѕ вЂ” РЅР°Р¶РјРёС‚Рµ, С‡С‚РѕР±С‹ РїРѕСЃРјРѕС‚СЂРµС‚СЊ"
                : ("РЎРѕС…СЂР°РЅРµРЅРѕ С„СЂР°Р·: " + count + " (РЅР°Р¶РјРёС‚Рµ, С‡С‚РѕР±С‹ СЃРєРѕРїРёСЂРѕРІР°С‚СЊ)"));
    }

    private void showHistoryDialog() {
        List<VoiceSettings.HistoryEntry> items = VoiceSettings.getHistory(this);
        if (items.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("РСЃС‚РѕСЂРёСЏ РґРёРєС‚РѕРІРѕРє")
                    .setMessage("Р—РґРµСЃСЊ Р±СѓРґСѓС‚ СЃРѕС…СЂР°РЅСЏС‚СЊСЃСЏ РїРѕСЃР»РµРґРЅРёРµ РЅР°РґРёРєС‚РѕРІР°РЅРЅС‹Рµ С„СЂР°Р·С‹ (РґРѕ 100 С€С‚.), С‡С‚РѕР±С‹ Р»СЋР±СѓСЋ РјРѕР¶РЅРѕ Р±С‹Р»Рѕ СЃРєРѕРїРёСЂРѕРІР°С‚СЊ РїРѕРІС‚РѕСЂРЅРѕ.")
                    .setPositiveButton("РћРљ", null)
                    .show();
            return;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());
        CharSequence[] labels = new CharSequence[items.size()];
        for (int i = 0; i < items.size(); i++) {
            VoiceSettings.HistoryEntry entry = items.get(i);
            String prefix = entry.timestamp > 0 ? ("[" + fmt.format(new Date(entry.timestamp)) + "] ") : "";
            labels[i] = prefix + entry.text;
        }
        new AlertDialog.Builder(this)
                .setTitle("РСЃС‚РѕСЂРёСЏ РґРёРєС‚РѕРІРѕРє (" + items.size() + ")")
                .setItems(labels, (d, which) -> {
                    VoiceSettings.HistoryEntry chosen = items.get(which);
                    try {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("GigaAM", chosen.text));
                            Toast.makeText(this, "РЎРєРѕРїРёСЂРѕРІР°РЅРѕ РІ Р±СѓС„РµСЂ", Toast.LENGTH_SHORT).show();
                        }
                    } catch (Throwable t) {
                        Toast.makeText(this, "РћС€РёР±РєР° РєРѕРїРёСЂРѕРІР°РЅРёСЏ: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton("РћС‡РёСЃС‚РёС‚СЊ", (d, w) -> {
                    VoiceSettings.clearHistory(this);
                    refreshHistorySummary();
                    Toast.makeText(this, "РСЃС‚РѕСЂРёСЏ РѕС‡РёС‰РµРЅР°", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Р—Р°РєСЂС‹С‚СЊ", null)
                .show();
    }

    private void refreshCloudSummary() {
        if (cloudSummaryView == null) return;
        int count = 0;
        if (!VoiceSettings.getElevenLabsKey(this).isEmpty()) count++;
        if (!VoiceSettings.getDeepgramKey(this).isEmpty()) count++;
        if (!VoiceSettings.getGroqKey(this).isEmpty()) count++;
        cloudSummaryView.setText(count == 0 ? "РљР»СЋС‡Рё РЅРµ Р·Р°РґР°РЅС‹" : ("РќР°СЃС‚СЂРѕРµРЅРѕ РєР»СЋС‡РµР№: " + count + " РёР· 3"));
    }

    private void onDownloadClicked() {
        if (isDownloading) {
            downloadCancelled.set(true);
            return;
        }
        if (VoiceModelManager.resolveActiveModelFile(this) != null) {
            refreshModelStatus();
            return;
        }
        isDownloading = true;
        downloadCancelled.set(false);
        downloadBtn.setEnabled(true);
        downloadBtn.setAlpha(1.0f);
        downloadBtn.setText("РћС‚РјРµРЅРёС‚СЊ");
        if (delBtn != null) {
            delBtn.setEnabled(false);
            delBtn.setAlpha(0.45f);
        }
        downloadProgress.setVisibility(View.VISIBLE);
        downloadProgress.setIndeterminate(true);
        String variant = VoiceSettings.getModelVariant(this);
        new Thread(() -> {
            try {
                File f = VoiceModelManager.downloadModel(this, variant, downloadCancelled, (done, total) ->
                        runOnUiThread(() -> {
                            if (total > 0) {
                                downloadProgress.setIndeterminate(false);
                                downloadProgress.setProgress((int) ((done * 100L) / total));
                                modelStatusView.setText(String.format("Р—Р°РіСЂСѓР·РєР°: %.1f / %.1f РњР‘",
                                        done / (1024f * 1024f), total / (1024f * 1024f)));
                            }
                        }));
                runOnUiThread(() -> Toast.makeText(this, "Р“РѕС‚РѕРІРѕ: " + f.getName(), Toast.LENGTH_SHORT).show());
            } catch (Throwable t) {
                runOnUiThread(() -> Toast.makeText(this, "РћС€РёР±РєР°: " + t.getMessage(), Toast.LENGTH_LONG).show());
            } finally {
                isDownloading = false;
                runOnUiThread(() -> {
                    downloadBtn.setText("РЎРєР°С‡Р°С‚СЊ РјРѕРґРµР»СЊ");
                    downloadProgress.setVisibility(View.GONE);
                    refreshModelStatus();
                });
            }
        }, "gboard-voice-dl").start();
    }

    private void refreshModelStatus() {
        if (modelStatusView == null) return;
        if (isDownloading) {
            if (downloadBtn != null) {
                downloadBtn.setEnabled(true);
                downloadBtn.setAlpha(1.0f);
                downloadBtn.setText("РћС‚РјРµРЅРёС‚СЊ");
            }
            if (delBtn != null) {
                delBtn.setEnabled(false);
                delBtn.setAlpha(0.45f);
            }
            return;
        }
        File active = VoiceModelManager.resolveActiveModelFile(this);
        if (active != null) {
            float mb = active.length() / (1024f * 1024f);
            modelStatusView.setText(String.format("РЈСЃС‚Р°РЅРѕРІР»РµРЅР°: %s (%.0f РњР‘)\n%s",
                    active.getName(), mb, active.getParent()));
            modelStatusView.setTextColor(colorOk);
            if (downloadBtn != null) {
                downloadBtn.setEnabled(false);
                downloadBtn.setAlpha(0.5f);
                downloadBtn.setText("РњРѕРґРµР»СЊ СЃРєР°С‡Р°РЅР°");
            }
            if (delBtn != null) {
                delBtn.setEnabled(true);
                delBtn.setAlpha(1.0f);
            }
        } else {
            String dir = VoiceModelManager.resolveTargetDir(this).getAbsolutePath();
            modelStatusView.setText("РќРµ СЃРєР°С‡Р°РЅР° вЂў РїР°РїРєР°: " + dir);
            modelStatusView.setTextColor(colorWarn);
            if (downloadBtn != null) {
                downloadBtn.setEnabled(true);
                downloadBtn.setAlpha(1.0f);
                downloadBtn.setText("РЎРєР°С‡Р°С‚СЊ РјРѕРґРµР»СЊ");
            }
            if (delBtn != null) {
                delBtn.setEnabled(false);
                delBtn.setAlpha(0.45f);
            }
        }
    }

    private void requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Throwable t) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (requestCode == REQ_EXPORT_JSON) {
                String json = VoiceSettingsBackup.exportJson(this);
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    os.write(json.getBytes(StandardCharsets.UTF_8));
                }
                Toast.makeText(this, "РќР°СЃС‚СЂРѕР№РєРё СЌРєСЃРїРѕСЂС‚РёСЂРѕРІР°РЅС‹", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQ_IMPORT_JSON) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                try (InputStream is = getContentResolver().openInputStream(uri)) {
                    byte[] buf = new byte[4096];
                    int r;
                    while ((r = is.read(buf)) > 0) bos.write(buf, 0, r);
                }
                VoiceSettingsBackup.importJson(this, new String(bos.toByteArray(), StandardCharsets.UTF_8));
                Toast.makeText(this, "РќР°СЃС‚СЂРѕР№РєРё РёРјРїРѕСЂС‚РёСЂРѕРІР°РЅС‹", Toast.LENGTH_SHORT).show();
                recreate();
            } else if (requestCode == REQ_IMPORT_YDIC) {
                File target = dev.electroundead.gboardvoice.yandexdict.GboardYandexDictSettings.getPrivateDictFile(this);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                try (InputStream is = getContentResolver().openInputStream(uri);
                     java.io.FileOutputStream fos = new java.io.FileOutputStream(target)) {
                    byte[] buf = new byte[32768];
                    int r;
                    while ((r = is.read(buf)) > 0) fos.write(buf, 0, r);
                }
                dev.electroundead.gboardvoice.yandexdict.GboardYandexDictSettings.setCustomFilePath(this, target.getAbsolutePath());
                refreshDictStatus();
                Toast.makeText(this, "РЎР»РѕРІР°СЂСЊ Р·Р°РіСЂСѓР¶РµРЅ (" + (target.length() / (1024 * 1024)) + " РњР‘)", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Toast.makeText(this, "РћС€РёР±РєР°: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshDictStatus() {
        if (dictStatusView == null) return;
        File active = dev.electroundead.gboardvoice.yandexdict.GboardYandexDictSettings.resolveActiveDictFile(this);
        if (active != null && active.isFile()) {
            dictStatusView.setText(String.format("Р¤Р°Р№Р»: %s (%.1f РњР‘)",
                    active.getName(), active.length() / (1024f * 1024f)));
            dictStatusView.setTextColor(colorOk);
        } else if (dev.electroundead.gboardvoice.yandexdict.GboardYandexDictSettings.isDownloadSuppressed(this)) {
            dictStatusView.setText("РЎР»РѕРІР°СЂСЊ СѓРґР°Р»С‘РЅ. Р§С‚РѕР±С‹ РІРµСЂРЅСѓС‚СЊ, РІС‹Р±РµСЂРёС‚Рµ С„Р°Р№Р» .ydic РєРЅРѕРїРєРѕР№ РЅРёР¶Рµ.");
            dictStatusView.setTextColor(colorWarn);
        } else {
            dictStatusView.setText("Р¤Р°Р№Р» .ydic РЅРµ РЅР°Р№РґРµРЅ (РІС‹Р±РµСЂРёС‚Рµ С„Р°Р№Р» РёР»Рё РїРѕР»РѕР¶РёС‚Рµ РІ /sdcard/Download/)");
            dictStatusView.setTextColor(colorWarn);
        }
    }

    // === Samsung Patches / One UI styled UI builders ===

    private TextView makeGroupLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(colorAccent);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(12), dp(16), dp(12), dp(6));
        return tv;
    }

    private LinearLayout makeGroupCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colorCard);
        bg.setCornerRadius(dp(20));
        card.setBackground(bg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            card.setClipToOutline(true);
        }
        return card;
    }

    private void addDivider(LinearLayout card) {
        View div = new View(this);
        div.setBackgroundColor(colorDivider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(16);
        lp.rightMargin = dp(16);
        card.addView(div, lp);
    }

    private TextView addMenuRow(LinearLayout card, String title, String subtitle, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackground(makeRippleBg(Color.TRANSPARENT, 0));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onClick.run());

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(colorTextPrimary);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        textCol.addView(t);

        TextView sub = new TextView(this);
        sub.setText(subtitle);
        sub.setTextColor(colorTextSecondary);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setPadding(0, dp(2), 0, 0);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(this);
        chevron.setText("\u203A");
        chevron.setTextColor(colorTextSecondary);
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        chevron.setPadding(dp(10), 0, 0, 0);
        row.addView(chevron);

        card.addView(row);
        return sub;
    }

    private interface BoolCallback {
        void onChanged(boolean checked);
    }

    private void addSwitchRow(LinearLayout card, String title, String subtitle, boolean checked, BoolCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(13), dp(16), dp(13));
        row.setBackground(makeRippleBg(Color.TRANSPARENT, 0));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(colorTextPrimary);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        textCol.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextColor(colorTextSecondary);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sub.setPadding(0, dp(2), 0, 0);
            textCol.addView(sub);
        }

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        styleSwitch(sw);
        sw.setOnCheckedChangeListener((b, isChecked) -> cb.onChanged(isChecked));

        row.setOnClickListener(v -> sw.toggle());

        row.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        swLp.leftMargin = dp(12);
        row.addView(sw, swLp);

        card.addView(row);
    }

    private void styleSwitch(Switch sw) {
        GradientDrawable trackOn = new GradientDrawable();
        trackOn.setShape(GradientDrawable.RECTANGLE);
        trackOn.setCornerRadius(dp(14));
        trackOn.setColor(colorAccent);
        trackOn.setSize(dp(46), dp(26));

        GradientDrawable trackOff = new GradientDrawable();
        trackOff.setShape(GradientDrawable.RECTANGLE);
        trackOff.setCornerRadius(dp(14));
        trackOff.setColor(isDark ? Color.parseColor("#3B404C") : Color.parseColor("#CBD2DC"));
        trackOff.setSize(dp(46), dp(26));

        StateListDrawable track = new StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked}, trackOn);
        track.addState(new int[]{}, trackOff);

        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(Color.WHITE);
        thumb.setSize(dp(22), dp(22));
        thumb.setStroke(dp(2), Color.TRANSPARENT);

        sw.setTrackDrawable(track);
        sw.setThumbDrawable(thumb);
        sw.setShowText(false);
    }

    private Button makePillButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(primary ? Color.WHITE : colorTextPrimary);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(makeRippleBg(primary ? colorAccent : colorBtnSecondary, dp(20)));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            b.setStateListAnimator(null);
        }
        return b;
    }

    private android.graphics.drawable.Drawable makeRippleBg(int fillColor, int radiusPx) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(fillColor);
        content.setCornerRadius(radiusPx);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE);
            mask.setCornerRadius(radiusPx);
            return new RippleDrawable(ColorStateList.valueOf(colorRipple),
                    fillColor == Color.TRANSPARENT ? null : content, mask);
        }
        return content;
    }

    private TextView makeDialogLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setPadding(0, dp(10), 0, dp(2));
        return tv;
    }

    private EditText makeDialogSecretInput(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return et;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private void showQuickMenuDialog() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        root.setPadding(pad, dp(12), pad, dp(8));

        TextView modeHeader = new TextView(this);
        modeHeader.setText("Режим диктовки");
        modeHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        modeHeader.setTypeface(null, Typeface.BOLD);
        modeHeader.setTextColor(colorTextSecondary);
        root.addView(modeHeader);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mrp.topMargin = dp(8);
        mrp.bottomMargin = dp(14);
        modeRow.setLayoutParams(mrp);

        Button btnModal = new Button(this);
        Button btnStream = new Button(this);
        btnModal.setText("Обычная");
        btnStream.setText("Стриминг");
        btnModal.setAllCaps(false);
        btnStream.setAllCaps(false);
        LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bp1.rightMargin = dp(6);
        btnModal.setLayoutParams(bp1);
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bp2.leftMargin = dp(6);
        btnStream.setLayoutParams(bp2);

        Runnable styleModes = () -> {
            boolean stream = VoiceSettings.isStreamMode(this);
            GradientDrawable activeBg = new GradientDrawable();
            activeBg.setColor(colorAccent);
            activeBg.setCornerRadius(dp(10));
            GradientDrawable idleBg = new GradientDrawable();
            idleBg.setColor(colorBtnSecondary);
            idleBg.setCornerRadius(dp(10));
            btnStream.setBackground(stream ? activeBg : idleBg);
            btnStream.setTextColor(stream ? Color.WHITE : colorTextPrimary);
            GradientDrawable activeBg2 = new GradientDrawable();
            activeBg2.setColor(colorAccent);
            activeBg2.setCornerRadius(dp(10));
            GradientDrawable idleBg2 = new GradientDrawable();
            idleBg2.setColor(colorBtnSecondary);
            idleBg2.setCornerRadius(dp(10));
            btnModal.setBackground(!stream ? activeBg2 : idleBg2);
            btnModal.setTextColor(!stream ? Color.WHITE : colorTextPrimary);
        };
        styleModes.run();
        btnModal.setOnClickListener(v -> {
            VoiceSettings.setDictationMode(this, VoiceSettings.DICTATION_MODE_MODAL);
            styleModes.run();
            Toast.makeText(this, "Режим: обычная диктовка", Toast.LENGTH_SHORT).show();
        });
        btnStream.setOnClickListener(v -> {
            VoiceSettings.setDictationMode(this, VoiceSettings.DICTATION_MODE_STREAM);
            styleModes.run();
            Toast.makeText(this, "Режим: стриминг", Toast.LENGTH_SHORT).show();
        });
        modeRow.addView(btnModal);
        modeRow.addView(btnStream);
        root.addView(modeRow);

        TextView provHeader = new TextView(this);
        provHeader.setText("Провайдер диктовки");
        provHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        provHeader.setTypeface(null, Typeface.BOLD);
        provHeader.setTextColor(colorTextSecondary);
        root.addView(provHeader);

        final String[] provIds = {
                VoiceSettings.PROVIDER_GIGAAM_DEV,
                VoiceSettings.PROVIDER_ELEVENLABS,
                VoiceSettings.PROVIDER_DEEPGRAM,
                VoiceSettings.PROVIDER_GROQ,
                VoiceSettings.PROVIDER_STOCK
        };
        final String[] provNames = {
                "GigaAM-Dev (офлайн)",
                "ElevenLabs",
                "Deepgram",
                "Groq Whisper",
                "Стоковый Google"
        };
        final TextView[] provViews = new TextView[provIds.length];
        Runnable styleProviders = () -> {
            String cur = VoiceSettings.getProvider(this);
            for (int i = 0; i < provIds.length; i++) {
                boolean sel = provIds[i].equals(cur);
                provViews[i].setText((sel ? "✓  " : "    ") + provNames[i]);
                provViews[i].setTextColor(sel ? colorAccent : colorTextPrimary);
                provViews[i].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
            }
        };
        for (int i = 0; i < provIds.length; i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tv.setPadding(dp(8), dp(10), dp(8), dp(10));
            tv.setOnClickListener(v -> {
                VoiceSettings.setProvider(this, provIds[idx]);
                styleProviders.run();
                Toast.makeText(this, "Провайдер: " + provNames[idx], Toast.LENGTH_SHORT).show();
            });
            provViews[i] = tv;
            root.addView(tv);
        }
        styleProviders.run();

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("GigaAM - быстрый выбор")
                .setView(root)
                .setNeutralButton("Все настройки", (d, w) -> {
                    Intent full = new Intent(this, VoiceSettingsActivity.class);
                    startActivity(full);
                    finish();
                })
                .setPositiveButton("Готово", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .create();
        dialog.show();
    }
}