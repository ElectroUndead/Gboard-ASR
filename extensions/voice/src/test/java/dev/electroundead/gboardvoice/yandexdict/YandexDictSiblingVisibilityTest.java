package dev.electroundead.gboardvoice.yandexdict;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.electroundead.gboardvoice.yandexdict.YandexDictSiblingPolicy.Action;
import org.junit.Test;

public class YandexDictSiblingVisibilityTest {

    @Test
    public void neverMutatesManagedFrameLayoutDirectChildVisibility() {
        for (Action action : Action.values()) {
            assertFalse(
                    "Direct sibling visibility must never be mutated (breaks AccessPointsBar suppressedSiblingId): " + action,
                    YandexDictSiblingPolicy.shouldMutateDirectSiblingVisibility(action));
        }
    }

    @Test
    public void stripVisibleDimsAllSiblingsWithoutMutatingVisibility() {
        assertEquals(Action.DIM_NON_CANDIDATE, YandexDictSiblingPolicy.resolve(true, false, false));
        assertEquals(Action.DIM_NON_CANDIDATE, YandexDictSiblingPolicy.resolve(true, true, false));
        assertEquals(Action.DIM_CANDIDATE_ONLY, YandexDictSiblingPolicy.resolve(true, false, true));
    }

    @Test
    public void stripHiddenAlwaysRestoresToolbarEvenWhenKeepStockHiddenIsOn() {
        assertEquals(Action.RESTORE_NON_CANDIDATE, YandexDictSiblingPolicy.resolve(false, false, false));
        assertEquals(Action.RESTORE_NON_CANDIDATE, YandexDictSiblingPolicy.resolve(false, true, false));
    }

    @Test
    public void stripHiddenRespectsKeepStockHiddenForCandidateHoldersOnly() {
        assertEquals(Action.RESTORE_CANDIDATE, YandexDictSiblingPolicy.resolve(false, false, true));
        assertEquals(Action.DIM_CANDIDATE_ONLY, YandexDictSiblingPolicy.resolve(false, true, true));
    }

    @Test
    public void sharedCandidatesAreaAndAccessPointsAreNeverClassifiedAsStockCandidates() {
        assertFalse(YandexDictSiblingPolicy.isStrictStockCandidate(
                "FrameLayout", ".candidates-area", "header_container", false));
        assertFalse(YandexDictSiblingPolicy.isStrictStockCandidate(
                "AccessPointsBar", ".access-point-bar", "access_points_bar", false));
        assertFalse(YandexDictSiblingPolicy.isStrictStockCandidate(
                "CandidatesFrameLayout", ".candidates-area", "softkey_holder_fixed_candidates", true));
        assertTrue(YandexDictSiblingPolicy.isStrictStockCandidate(
                "FixedSizeCandidatesHolderView", null, "softkey_holder_fixed_candidates", false));
        assertTrue(YandexDictSiblingPolicy.isStrictStockCandidate(
                "SoftKeyView", ".for-candidate-key", null, false));
    }
}
