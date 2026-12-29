package dev.electroundead.gboardvoice.yandexdict;

/**
 * Pure visibility decision policy for direct children of Gboard's ManagedFrameLayout header host.
 *
 * CRITICAL INVARIANT: Gboard's ManagedFrameLayout coordinates AccessPointsBar (toolbar shortcuts)
 * and ProactiveSuggestionsHolderView via {@code app:suppressedSiblingId="@id/softkey_holder_fixed_candidates"}.
 * Whenever {@code softkey_holder_fixed_candidates} is changed from {@code GONE} to {@code INVISIBLE}
 * or {@code VISIBLE}, ManagedFrameLayout suppresses AccessPointsBar and all toolbar shortcuts vanish.
 *
 * Therefore YDIC NEVER mutates {@code setVisibility()} on any direct child of ManagedFrameLayout:
 * - While the YDIC strip is visible, all siblings are dimmed with {@code alpha = 0f} only (the
 *   clickable YDIC strip on top absorbs touches).
 * - While the YDIC strip is hidden, non-candidate siblings always get their alpha restored to 1f,
 *   and stock-candidate hiding ({@code keepStockHidden}) only sets {@code alpha = 0f} on the
 *   candidate holder (plus hiding leaf {@code .for-candidate-key} SoftKeyViews inside it).
 */
final class YandexDictSiblingPolicy {
    enum Action {
        DIM_NON_CANDIDATE,
        DIM_CANDIDATE_ONLY,
        RESTORE_NON_CANDIDATE,
        RESTORE_CANDIDATE
    }

    private YandexDictSiblingPolicy() {}

    static Action resolve(boolean stripVisible, boolean keepStockHidden, boolean isStrictCandidate) {
        if (stripVisible) {
            return isStrictCandidate ? Action.DIM_CANDIDATE_ONLY : Action.DIM_NON_CANDIDATE;
        }
        if (keepStockHidden && isStrictCandidate) {
            return Action.DIM_CANDIDATE_ONLY;
        }
        return isStrictCandidate ? Action.RESTORE_CANDIDATE : Action.RESTORE_NON_CANDIDATE;
    }

    static boolean shouldMutateDirectSiblingVisibility(Action action) {
        // NEVER mutate visibility on ManagedFrameLayout direct children.
        return false;
    }

    static boolean isStrictStockCandidate(
            String simpleClassName,
            String tag,
            String idEntryName,
            boolean containsAccessPoints) {
        if (containsAccessPoints) {
            return false;
        }
        if (simpleClassName != null && simpleClassName.contains("AccessPoints")) {
            return false;
        }
        if (tag != null && (tag.contains(".access-point") || tag.contains(".for-access-point"))) {
            return false;
        }
        if (simpleClassName != null && simpleClassName.contains("Candidates")) {
            return true;
        }
        if (tag != null && tag.contains(".for-candidate-key")) {
            return true;
        }
        return "softkey_holder_fixed_candidates".equals(idEntryName);
    }
}
