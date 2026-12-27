package dev.jason.gboardpatches.extension.backuprestore;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One UI-inspired stateful restore picker view:
 * hero summary card, Merge / Full replace segmented control, inline search bar,
 * quick select/expand controls, and collapsible module-level accordion cards.
 *
 * Selection is strictly atomic at the module level so interdependent patch keys
 * can never be restored in a half-broken state.
 */
final class GboardRestorePickerView extends LinearLayout {

    interface Callbacks {
        void onModeChanged(GboardPatchesBackupManager.RestoreMode mode);

        void onModuleSelectionToggled(String moduleId);

        void onSelectModules(List<String> moduleIds, boolean select);

        void onModuleExpandToggled(String moduleId);

        void onSetModulesExpanded(List<String> moduleIds, boolean expanded);

        void onSearchQueryChanged(String query);
    }

    static final class KeyItem {
        final String title;
        final String statusLabel;
        final String valueDetail;
        final GboardPatchesBackupManager.ChangeStatus status;

        KeyItem(String title, String statusLabel, String valueDetail,
                GboardPatchesBackupManager.ChangeStatus status) {
            this.title = title;
            this.statusLabel = statusLabel;
            this.valueDetail = valueDetail;
            this.status = status;
        }

        boolean matchesQuery(String lowerQuery) {
            return (title != null && title.toLowerCase(Locale.ROOT).contains(lowerQuery))
                    || (valueDetail != null
                            && valueDetail.toLowerCase(Locale.ROOT).contains(lowerQuery));
        }
    }

    static final class ModuleItem {
        final String moduleId;
        final String title;
        final List<KeyItem> visibleChanges;
        final int addedCount;
        final int changedCount;
        final int removedCount;
        final int unchangedCount;

        ModuleItem(String moduleId, String title, List<KeyItem> visibleChanges,
                int addedCount, int changedCount, int removedCount, int unchangedCount) {
            this.moduleId = moduleId;
            this.title = title;
            this.visibleChanges = visibleChanges;
            this.addedCount = addedCount;
            this.changedCount = changedCount;
            this.removedCount = removedCount;
            this.unchangedCount = unchangedCount;
        }

        int changeCount() {
            return visibleChanges.size();
        }
    }

    static final class Labels {
        final String mergeShort;
        final String replaceShort;
        final String mergeDesc;
        final String replaceDesc;
        final String searchHint;
        final String selectAll;
        final String deselectAll;
        final String selectMatches;
        final String clearMatches;
        final String expandAll;
        final String collapseAll;
        final String moduleUpToDate;
        final String noMatches;
        final String noChanges;
        final String selectedModulesFormat;
        final String summaryFormat;
        final String moduleChangesFormat;

        Labels(String mergeShort, String replaceShort, String mergeDesc, String replaceDesc,
                String searchHint, String selectAll, String deselectAll,
                String selectMatches, String clearMatches,
                String expandAll, String collapseAll,
                String moduleUpToDate, String noMatches, String noChanges,
                String selectedModulesFormat, String summaryFormat, String moduleChangesFormat) {
            this.mergeShort = mergeShort;
            this.replaceShort = replaceShort;
            this.mergeDesc = mergeDesc;
            this.replaceDesc = replaceDesc;
            this.searchHint = searchHint;
            this.selectAll = selectAll;
            this.deselectAll = deselectAll;
            this.selectMatches = selectMatches;
            this.clearMatches = clearMatches;
            this.expandAll = expandAll;
            this.collapseAll = collapseAll;
            this.moduleUpToDate = moduleUpToDate;
            this.noMatches = noMatches;
            this.noChanges = noChanges;
            this.selectedModulesFormat = selectedModulesFormat;
            this.summaryFormat = summaryFormat;
            this.moduleChangesFormat = moduleChangesFormat;
        }
    }

    private final UiColors colors;
    private final Labels labels;
    private final Callbacks callbacks;

    private final TextView summaryTitleView;
    private final TextView summaryModeBadgeView;
    private final TextView summaryDetailView;

    private final TextView mergeSegmentView;
    private final TextView replaceSegmentView;
    private final TextView modeDescriptionView;

    private final EditText searchEditText;
    private final View searchClearView;

    private final TextView selectToggleChip;
    private final TextView expandToggleChip;

    private final LinearLayout moduleListContainer;

    private List<ModuleItem> currentModules = new ArrayList<>();
    private Set<String> currentSelectedIds;
    private Set<String> currentExpandedIds;
    private GboardPatchesBackupManager.RestoreMode currentMode =
            GboardPatchesBackupManager.RestoreMode.MERGE;
    private String currentQuery = "";
    private boolean suppressSearchCallbacks;

    GboardRestorePickerView(Context context, Labels labels, Callbacks callbacks) {
        super(context);
        this.colors = new UiColors(context);
        this.labels = labels;
        this.callbacks = callbacks;

        setOrientation(VERTICAL);
        setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1. Hero summary card
        LinearLayout summaryCard = new LinearLayout(context);
        summaryCard.setOrientation(VERTICAL);
        summaryCard.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable summaryBg = new GradientDrawable();
        summaryBg.setColor(colors.accentContainer);
        summaryBg.setCornerRadius(dp(24));
        summaryBg.setStroke(dp(1), colors.accentStroke);
        summaryCard.setBackground(summaryBg);

        LinearLayout summaryHeaderRow = new LinearLayout(context);
        summaryHeaderRow.setOrientation(HORIZONTAL);
        summaryHeaderRow.setGravity(Gravity.CENTER_VERTICAL);

        summaryTitleView = new TextView(context);
        summaryTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        summaryTitleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        summaryTitleView.setTextColor(colors.onAccentContainer);
        summaryHeaderRow.addView(summaryTitleView, new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        summaryModeBadgeView = new TextView(context);
        summaryModeBadgeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        summaryModeBadgeView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        summaryModeBadgeView.setTextColor(colors.onAccent);
        summaryModeBadgeView.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(colors.accent);
        badgeBg.setCornerRadius(dp(12));
        summaryModeBadgeView.setBackground(badgeBg);
        summaryHeaderRow.addView(summaryModeBadgeView, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        summaryCard.addView(summaryHeaderRow, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        summaryDetailView = new TextView(context);
        summaryDetailView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        summaryDetailView.setTextColor(colors.onAccentContainer);
        LayoutParams detailLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detailLp.topMargin = dp(6);
        summaryCard.addView(summaryDetailView, detailLp);

        LayoutParams summaryCardLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryCardLp.bottomMargin = dp(12);
        addView(summaryCard, summaryCardLp);

        // 2. One UI Restore Mode segmented selector card
        LinearLayout modeCard = new LinearLayout(context);
        modeCard.setOrientation(VERTICAL);
        modeCard.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable modeCardBg = new GradientDrawable();
        modeCardBg.setColor(colors.surface);
        modeCardBg.setCornerRadius(dp(24));
        modeCardBg.setStroke(dp(1), colors.surfaceStroke);
        modeCard.setBackground(modeCardBg);

        LinearLayout segmentContainer = new LinearLayout(context);
        segmentContainer.setOrientation(HORIZONTAL);
        segmentContainer.setPadding(dp(4), dp(4), dp(4), dp(4));
        GradientDrawable segTrackBg = new GradientDrawable();
        segTrackBg.setColor(colors.surfaceAlt);
        segTrackBg.setCornerRadius(dp(20));
        segmentContainer.setBackground(segTrackBg);

        mergeSegmentView = buildSegmentButton(context, labels.mergeShort, () -> {
            if (currentMode != GboardPatchesBackupManager.RestoreMode.MERGE) {
                callbacks.onModeChanged(GboardPatchesBackupManager.RestoreMode.MERGE);
            }
        });
        replaceSegmentView = buildSegmentButton(context, labels.replaceShort, () -> {
            if (currentMode != GboardPatchesBackupManager.RestoreMode.REPLACE) {
                callbacks.onModeChanged(GboardPatchesBackupManager.RestoreMode.REPLACE);
            }
        });
        segmentContainer.addView(mergeSegmentView, new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LayoutParams replaceLp = new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        replaceLp.leftMargin = dp(4);
        segmentContainer.addView(replaceSegmentView, replaceLp);

        modeCard.addView(segmentContainer, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        modeDescriptionView = new TextView(context);
        modeDescriptionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        modeDescriptionView.setTextColor(colors.textSecondary);
        modeDescriptionView.setPadding(dp(4), dp(10), dp(4), 0);
        modeCard.addView(modeDescriptionView, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LayoutParams modeCardLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        modeCardLp.bottomMargin = dp(12);
        addView(modeCard, modeCardLp);

        // 3. Inline One UI search bar
        LinearLayout searchBar = new LinearLayout(context);
        searchBar.setOrientation(HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setMinimumHeight(dp(48));
        searchBar.setPadding(dp(14), dp(4), dp(6), dp(4));
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(colors.surface);
        searchBg.setCornerRadius(dp(24));
        searchBg.setStroke(dp(1), colors.surfaceStroke);
        searchBar.setBackground(searchBg);

        SearchIconView searchIcon = new SearchIconView(context, colors.textSecondary);
        LayoutParams iconLp = new LayoutParams(dp(20), dp(20));
        iconLp.rightMargin = dp(10);
        searchBar.addView(searchIcon, iconLp);

        searchEditText = new EditText(context);
        searchEditText.setSingleLine(true);
        searchEditText.setBackground(null);
        searchEditText.setHint(labels.searchHint);
        searchEditText.setHintTextColor(colors.textTertiary);
        searchEditText.setTextColor(colors.textPrimary);
        searchEditText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        searchEditText.setImeOptions(
                EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchEditText.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressSearchCallbacks) {
                    return;
                }
                String query = s == null ? "" : s.toString();
                updateClearVisibility(query);
                callbacks.onSearchQueryChanged(query);
            }
        });
        searchBar.addView(searchEditText, new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout clearFrame = new FrameLayout(context);
        clearFrame.setLayoutParams(new LayoutParams(dp(36), dp(36)));
        clearFrame.setBackground(buildRipple(dp(18), colors.surfaceAlt));
        clearFrame.setClickable(true);
        clearFrame.setFocusable(true);
        ClearIconView clearIcon = new ClearIconView(context, colors.textSecondary);
        clearFrame.addView(clearIcon, new FrameLayout.LayoutParams(
                dp(18), dp(18), Gravity.CENTER));
        clearFrame.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            searchEditText.setText("");
        });
        clearFrame.setVisibility(GONE);
        searchClearView = clearFrame;
        searchBar.addView(clearFrame);

        LayoutParams searchLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.bottomMargin = dp(10);
        addView(searchBar, searchLp);

        // 4. Quick controls row (Select all / Deselect all + Expand all / Collapse all)
        LinearLayout controlsRow = new LinearLayout(context);
        controlsRow.setOrientation(HORIZONTAL);
        controlsRow.setGravity(Gravity.CENTER_VERTICAL);

        selectToggleChip = buildControlChip(context, () -> {
            List<ModuleItem> visible = filteredModules();
            if (visible.isEmpty()) {
                return;
            }
            boolean allSelected = areAllSelected(visible);
            List<String> ids = new ArrayList<>(visible.size());
            for (ModuleItem item : visible) {
                ids.add(item.moduleId);
            }
            callbacks.onSelectModules(ids, !allSelected);
        });
        expandToggleChip = buildControlChip(context, () -> {
            List<ModuleItem> visible = filteredModules();
            if (visible.isEmpty()) {
                return;
            }
            boolean anyCollapsed = hasAnyCollapsed(visible);
            List<String> ids = new ArrayList<>(visible.size());
            for (ModuleItem item : visible) {
                ids.add(item.moduleId);
            }
            callbacks.onSetModulesExpanded(ids, anyCollapsed);
        });

        controlsRow.addView(selectToggleChip, new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LayoutParams expandLp = new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        expandLp.leftMargin = dp(8);
        controlsRow.addView(expandToggleChip, expandLp);

        LayoutParams controlsLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        controlsLp.bottomMargin = dp(12);
        addView(controlsRow, controlsLp);

        // 5. Module accordion list container
        moduleListContainer = new LinearLayout(context);
        moduleListContainer.setOrientation(VERTICAL);
        addView(moduleListContainer, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void renderState(
            GboardPatchesBackupManager.RestoreMode mode,
            List<ModuleItem> modules,
            Set<String> selectedModuleIds,
            Set<String> expandedModuleIds,
            String searchQuery) {
        this.currentMode = mode == null ? GboardPatchesBackupManager.RestoreMode.MERGE : mode;
        this.currentModules = modules == null ? new ArrayList<>() : modules;
        this.currentSelectedIds = selectedModuleIds;
        this.currentExpandedIds = expandedModuleIds;
        this.currentQuery = searchQuery == null ? "" : searchQuery;

        if (!TextUtils.equals(searchEditText.getText(), this.currentQuery)) {
            suppressSearchCallbacks = true;
            searchEditText.setText(this.currentQuery);
            searchEditText.setSelection(this.currentQuery.length());
            suppressSearchCallbacks = false;
        }
        updateClearVisibility(this.currentQuery);
        updateModeSegmentStyles();
        updateSummaryCard();
        rebuildModuleCards();
    }

    private void updateClearVisibility(String query) {
        searchClearView.setVisibility(query != null && !query.isEmpty() ? VISIBLE : GONE);
    }

    private void updateModeSegmentStyles() {
        boolean isMerge = currentMode == GboardPatchesBackupManager.RestoreMode.MERGE;
        styleSegmentButton(mergeSegmentView, isMerge);
        styleSegmentButton(replaceSegmentView, !isMerge);
        modeDescriptionView.setText(isMerge ? labels.mergeDesc : labels.replaceDesc);
        summaryModeBadgeView.setText(isMerge ? labels.mergeShort : labels.replaceShort);
    }

    private void updateSummaryCard() {
        int totalModules = currentModules.size();
        int selectedModules = 0;
        int added = 0;
        int changed = 0;
        int removed = 0;
        int unchanged = 0;
        for (ModuleItem module : currentModules) {
            if (isSelected(module.moduleId)) {
                selectedModules++;
                added += module.addedCount;
                changed += module.changedCount;
                removed += module.removedCount;
                unchanged += module.unchangedCount;
            }
        }
        summaryTitleView.setText(String.format(
                labels.selectedModulesFormat, selectedModules, totalModules));
        if (added == 0 && changed == 0 && removed == 0) {
            summaryDetailView.setText(labels.noChanges);
        } else {
            summaryDetailView.setText(String.format(
                    labels.summaryFormat, added, changed, removed, unchanged));
        }
    }

    private void rebuildModuleCards() {
        List<ModuleItem> visible = filteredModules();
        boolean hasQuery = !currentQuery.trim().isEmpty();

        // Update quick control chips
        boolean hasVisible = !visible.isEmpty();
        boolean allSelected = hasVisible && areAllSelected(visible);
        if (hasQuery) {
            selectToggleChip.setText(allSelected ? labels.clearMatches : labels.selectMatches);
        } else {
            selectToggleChip.setText(allSelected ? labels.deselectAll : labels.selectAll);
        }
        selectToggleChip.setEnabled(hasVisible);
        selectToggleChip.setAlpha(hasVisible ? 1f : 0.45f);

        boolean anyCollapsed = hasVisible && hasAnyCollapsed(visible);
        expandToggleChip.setText(anyCollapsed ? labels.expandAll : labels.collapseAll);
        expandToggleChip.setEnabled(hasVisible);
        expandToggleChip.setAlpha(hasVisible ? 1f : 0.45f);

        moduleListContainer.removeAllViews();
        if (visible.isEmpty()) {
            TextView emptyView = new TextView(getContext());
            emptyView.setText(hasQuery ? labels.noMatches : labels.noChanges);
            emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            emptyView.setTextColor(colors.textSecondary);
            emptyView.setGravity(Gravity.CENTER);
            emptyView.setPadding(dp(20), dp(28), dp(20), dp(28));
            GradientDrawable emptyBg = new GradientDrawable();
            emptyBg.setColor(colors.surface);
            emptyBg.setCornerRadius(dp(22));
            emptyBg.setStroke(dp(1), colors.surfaceStroke);
            emptyView.setBackground(emptyBg);
            moduleListContainer.addView(emptyView, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }

        String lowerQuery = currentQuery.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < visible.size(); i++) {
            ModuleItem module = visible.get(i);
            View card = buildModuleCard(module, lowerQuery);
            LayoutParams cardLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                cardLp.topMargin = dp(8);
            }
            moduleListContainer.addView(card, cardLp);
        }
    }

    private View buildModuleCard(ModuleItem module, String lowerQuery) {
        Context ctx = getContext();
        boolean selected = isSelected(module.moduleId);
        boolean expanded = isExpanded(module.moduleId) || !lowerQuery.isEmpty();

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(colors.surface);
        cardBg.setCornerRadius(dp(22));
        cardBg.setStroke(dp(1), selected ? colors.selectedCardStroke : colors.surfaceStroke);
        card.setBackground(cardBg);

        // Header row: [Circular checkbox] [Title + Change count] [Chevron]
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(64));
        header.setPadding(dp(8), dp(10), dp(14), dp(10));
        header.setBackground(buildRipple(dp(22), colors.surfaceAlt));
        header.setClickable(true);
        header.setFocusable(true);
        header.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            callbacks.onModuleExpandToggled(module.moduleId);
        });

        // Dedicated 44dp touch target for module checkbox
        FrameLayout checkTarget = new FrameLayout(ctx);
        checkTarget.setLayoutParams(new LayoutParams(dp(44), dp(44)));
        checkTarget.setBackground(buildRipple(dp(22), colors.surfaceAlt));
        checkTarget.setClickable(true);
        checkTarget.setFocusable(true);
        CircularCheckboxView checkbox = new CircularCheckboxView(ctx, colors, selected);
        checkTarget.addView(checkbox, new FrameLayout.LayoutParams(
                dp(22), dp(22), Gravity.CENTER));
        checkTarget.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            callbacks.onModuleSelectionToggled(module.moduleId);
        });
        header.addView(checkTarget);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(VERTICAL);
        textCol.setPadding(dp(6), 0, dp(10), 0);

        TextView titleView = new TextView(ctx);
        titleView.setText(module.title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleView.setTextColor(selected ? colors.textPrimary : colors.textSecondary);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView subView = new TextView(ctx);
        int changes = module.changeCount();
        if (changes > 0) {
            subView.setText(String.format(labels.moduleChangesFormat, changes));
            subView.setTextColor(selected ? colors.accent : colors.textTertiary);
        } else {
            subView.setText(labels.moduleUpToDate);
            subView.setTextColor(colors.textTertiary);
        }
        subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        LayoutParams subLp = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        textCol.addView(subView, subLp);

        header.addView(textCol, new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ChevronView chevron = new ChevronView(ctx, colors.textSecondary);
        chevron.setRotation(expanded ? 180f : 0f);
        header.addView(chevron, new LayoutParams(dp(20), dp(20)));

        card.addView(header, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Expanded read-only diff list
        if (expanded) {
            View divider = new View(ctx);
            divider.setBackgroundColor(colors.surfaceStroke);
            LayoutParams divLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            divLp.leftMargin = dp(18);
            divLp.rightMargin = dp(18);
            card.addView(divider, divLp);

            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(VERTICAL);
            body.setPadding(dp(18), dp(10), dp(18), dp(14));

            List<KeyItem> itemsToShow = filterKeysForModule(module, lowerQuery);
            if (itemsToShow.isEmpty()) {
                TextView emptyNote = new TextView(ctx);
                emptyNote.setText(labels.moduleUpToDate);
                emptyNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                emptyNote.setTextColor(colors.textTertiary);
                body.addView(emptyNote);
            } else {
                for (int k = 0; k < itemsToShow.size(); k++) {
                    View keyRow = buildKeyDiffRow(itemsToShow.get(k));
                    LayoutParams rowLp = new LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (k > 0) {
                        rowLp.topMargin = dp(10);
                    }
                    body.addView(keyRow, rowLp);
                }
            }
            card.addView(body, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        return card;
    }

    private View buildKeyDiffRow(KeyItem item) {
        Context ctx = getContext();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(VERTICAL);

        LinearLayout topLine = new LinearLayout(ctx);
        topLine.setOrientation(HORIZONTAL);
        topLine.setGravity(Gravity.CENTER_VERTICAL);

        TextView keyTitle = new TextView(ctx);
        keyTitle.setText(item.title);
        keyTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        keyTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        keyTitle.setTextColor(colors.textPrimary);
        keyTitle.setMaxLines(2);
        keyTitle.setEllipsize(TextUtils.TruncateAt.END);
        topLine.addView(keyTitle, new LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView statusChip = new TextView(ctx);
        statusChip.setText(item.statusLabel);
        statusChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        statusChip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        statusChip.setPadding(dp(8), dp(2), dp(8), dp(2));
        GradientDrawable chipBg = new GradientDrawable();
        chipBg.setCornerRadius(dp(8));
        switch (item.status) {
            case ADDED -> {
                chipBg.setColor(colors.addedBg);
                statusChip.setTextColor(colors.addedFg);
            }
            case REMOVED -> {
                chipBg.setColor(colors.removedBg);
                statusChip.setTextColor(colors.removedFg);
            }
            default -> {
                chipBg.setColor(colors.changedBg);
                statusChip.setTextColor(colors.changedFg);
            }
        }
        statusChip.setBackground(chipBg);
        LayoutParams chipLp = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipLp.leftMargin = dp(8);
        topLine.addView(statusChip, chipLp);

        row.addView(topLine, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (item.valueDetail != null && !item.valueDetail.isEmpty()) {
            TextView detailView = new TextView(ctx);
            detailView.setText(item.valueDetail);
            detailView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            detailView.setTextColor(colors.textSecondary);
            LayoutParams valLp = new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            valLp.topMargin = dp(2);
            row.addView(detailView, valLp);
        }

        return row;
    }

    private List<ModuleItem> filteredModules() {
        String lower = currentQuery.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) {
            return currentModules;
        }
        List<ModuleItem> result = new ArrayList<>();
        for (ModuleItem module : currentModules) {
            if (moduleMatchesQuery(module, lower)) {
                result.add(module);
            }
        }
        return result;
    }

    private static boolean moduleMatchesQuery(ModuleItem module, String lowerQuery) {
        if (module.title != null && module.title.toLowerCase(Locale.ROOT).contains(lowerQuery)) {
            return true;
        }
        for (KeyItem item : module.visibleChanges) {
            if (item.matchesQuery(lowerQuery)) {
                return true;
            }
        }
        return false;
    }

    private static List<KeyItem> filterKeysForModule(ModuleItem module, String lowerQuery) {
        if (lowerQuery.isEmpty()
                || (module.title != null
                        && module.title.toLowerCase(Locale.ROOT).contains(lowerQuery))) {
            return module.visibleChanges;
        }
        List<KeyItem> matching = new ArrayList<>();
        for (KeyItem item : module.visibleChanges) {
            if (item.matchesQuery(lowerQuery)) {
                matching.add(item);
            }
        }
        return matching;
    }

    private boolean isSelected(String moduleId) {
        return currentSelectedIds != null && currentSelectedIds.contains(moduleId);
    }

    private boolean isExpanded(String moduleId) {
        return currentExpandedIds != null && currentExpandedIds.contains(moduleId);
    }

    private boolean areAllSelected(List<ModuleItem> modules) {
        for (ModuleItem module : modules) {
            if (!isSelected(module.moduleId)) {
                return false;
            }
        }
        return true;
    }

    private boolean hasAnyCollapsed(List<ModuleItem> modules) {
        for (ModuleItem module : modules) {
            if (!isExpanded(module.moduleId)) {
                return true;
            }
        }
        return false;
    }

    private TextView buildSegmentButton(Context context, String label, Runnable onClick) {
        TextView btn = new TextView(context);
        btn.setText(label);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btn.setMinimumHeight(dp(40));
        btn.setPadding(dp(12), dp(8), dp(12), dp(8));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            onClick.run();
        });
        return btn;
    }

    private void styleSegmentButton(TextView button, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        if (active) {
            bg.setColor(colors.accent);
            button.setTextColor(colors.onAccent);
        } else {
            bg.setColor(Color.TRANSPARENT);
            button.setTextColor(colors.textSecondary);
        }
        button.setBackground(bg);
    }

    private TextView buildControlChip(Context context, Runnable onClick) {
        TextView chip = new TextView(context);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chip.setTextColor(colors.textPrimary);
        chip.setMinimumHeight(dp(40));
        chip.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colors.surface);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), colors.surfaceStroke);
        chip.setBackground(wrapRipple(bg, dp(20), colors.surfaceAlt));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(v -> {
            if (!v.isEnabled()) {
                return;
            }
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            onClick.run();
        });
        return chip;
    }

    private android.graphics.drawable.Drawable buildRipple(int radiusPx, int rippleColor) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radiusPx);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
        }
        return null;
    }

    private android.graphics.drawable.Drawable wrapRipple(
            GradientDrawable content, int radiusPx, int rippleColor) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE);
            mask.setCornerRadius(radiusPx);
            return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
        }
        return content;
    }

    private int dp(int value) {
        return Math.max(1, Math.round(value * getResources().getDisplayMetrics().density));
    }

    private static final class UiColors {
        final int surface;
        final int surfaceAlt;
        final int surfaceStroke;
        final int selectedCardStroke;
        final int textPrimary;
        final int textSecondary;
        final int textTertiary;
        final int accent;
        final int onAccent;
        final int accentContainer;
        final int onAccentContainer;
        final int accentStroke;
        final int addedBg;
        final int addedFg;
        final int changedBg;
        final int changedFg;
        final int removedBg;
        final int removedFg;

        UiColors(Context context) {
            boolean dark = (context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            surface = dark ? 0xFF161B24 : 0xFFFFFFFF;
            surfaceAlt = dark ? 0xFF1E2532 : 0xFFE8EDF5;
            surfaceStroke = dark ? 0x24FFFFFF : 0x1C141923;
            selectedCardStroke = dark ? 0x557AB2FF : 0x4D0A66FF;
            textPrimary = dark ? 0xFFF3F6FC : 0xFF141923;
            textSecondary = dark ? 0xFFA1ACBE : 0xFF5A6475;
            textTertiary = dark ? 0xFF7B8699 : 0xFF7C8698;
            accent = dark ? 0xFF7AB2FF : 0xFF0A66FF;
            onAccent = dark ? 0xFF0A1D3B : 0xFFFFFFFF;
            accentContainer = dark ? 0xFF1F3354 : 0xFFDCE8FF;
            onAccentContainer = dark ? 0xFFD9E9FF : 0xFF0D2E66;
            accentStroke = dark ? 0x667AB2FF : 0x550A66FF;
            addedBg = dark ? 0x2934C759 : 0x1F188038;
            addedFg = dark ? 0xFF7AE596 : 0xFF137333;
            changedBg = dark ? 0x297AB2FF : 0x1F0A66FF;
            changedFg = dark ? 0xFF9AC5FF : 0xFF0A55D1;
            removedBg = dark ? 0x29FF8A4C : 0x1FC75A00;
            removedFg = dark ? 0xFFFFB284 : 0xFFB04A00;
        }
    }

    private static final class CircularCheckboxView extends View {
        private final UiColors colors;
        private final boolean checked;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path checkPath = new Path();

        CircularCheckboxView(Context context, UiColors colors, boolean checked) {
            super(context);
            this.colors = colors;
            this.checked = checked;
            float density = context.getResources().getDisplayMetrics().density;
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(colors.accent);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(density * 1.75f);
            strokePaint.setColor(colors.textTertiary);
            checkPaint.setStyle(Paint.Style.STROKE);
            checkPaint.setStrokeWidth(density * 2.1f);
            checkPaint.setStrokeCap(Paint.Cap.ROUND);
            checkPaint.setStrokeJoin(Paint.Join.ROUND);
            checkPaint.setColor(colors.onAccent);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - strokePaint.getStrokeWidth();
            if (radius <= 0f) {
                return;
            }
            if (checked) {
                canvas.drawCircle(cx, cy, radius + strokePaint.getStrokeWidth() * 0.5f, fillPaint);
                checkPath.reset();
                checkPath.moveTo(cx - radius * 0.44f, cy + radius * 0.02f);
                checkPath.lineTo(cx - radius * 0.12f, cy + radius * 0.34f);
                checkPath.lineTo(cx + radius * 0.48f, cy - radius * 0.32f);
                canvas.drawPath(checkPath, checkPaint);
            } else {
                canvas.drawCircle(cx, cy, radius, strokePaint);
            }
        }
    }

    private static final class ChevronView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        ChevronView(Context context, int color) {
            super(context);
            float density = context.getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density * 1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            path.reset();
            path.moveTo(w * 0.25f, h * 0.38f);
            path.lineTo(w * 0.50f, h * 0.63f);
            path.lineTo(w * 0.75f, h * 0.38f);
            canvas.drawPath(path, paint);
        }
    }

    private static final class SearchIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        SearchIconView(Context context, int color) {
            super(context);
            float density = context.getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density * 1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(w, h) * 0.30f;
            float cx = w * 0.43f;
            float cy = h * 0.43f;
            canvas.drawCircle(cx, cy, r, paint);
            float offset = r * 0.72f;
            canvas.drawLine(cx + offset, cy + offset, w * 0.84f, h * 0.84f, paint);
        }
    }

    private static final class ClearIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ClearIconView(Context context, int color) {
            super(context);
            float density = context.getResources().getDisplayMetrics().density;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density * 1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            canvas.drawLine(w * 0.26f, h * 0.26f, w * 0.74f, h * 0.74f, paint);
            canvas.drawLine(w * 0.74f, h * 0.26f, w * 0.26f, h * 0.74f, paint);
        }
    }
}
