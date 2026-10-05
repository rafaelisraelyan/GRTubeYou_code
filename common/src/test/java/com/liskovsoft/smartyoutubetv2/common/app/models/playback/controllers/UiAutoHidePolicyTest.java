package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * GRTubeYou: the overlay auto-hide decision, and the loop it replaces.
 *
 * <p>Plain JUnit, no Robolectric. {@link UiAutoHidePolicy} is four booleans in and an enum out on
 * purpose - the rule from the VoteIconTint work is that a decision separated from resource
 * reading can be tested by execution, and only such a decision can.
 *
 * <p>Found in a user's bug report log: the handler re-armed itself every 3.000 seconds for
 * twenty-four minutes (475 times) while the video sat paused, because the branch it re-armed from
 * tested {@code isPlaying()} alone and a pause is not a transient state. The log showed it as
 * 952 identical lines out of 1495.
 */
public class UiAutoHidePolicyTest {
    private static UiAutoHidePolicy.Action decide(boolean playing, boolean playWhenReady, boolean dialog,
                                                   boolean controls) {
        return UiAutoHidePolicy.decide(playing, playWhenReady, dialog, controls);
    }

    // ---- the one case that hides -------------------------------------------------

    @Test
    public void playingWithControlsUp_hidesTheOverlay() {
        assertEquals(UiAutoHidePolicy.Action.HIDE_OVERLAY, decide(true, true, false, true));
    }

    // ---- THE BUG ---------------------------------------------------------------
    // A pause is not a transient state. The old code re-armed from here forever.

    @Test
    public void pausedVideo_doesNotReArmTheTimer() {
        // The whole bug in one line: not playing, playback switched off, nothing of ours on top.
        assertEquals("a paused video must not start the retry loop that produced 475 timer "
                        + "restarts and 952 log lines",
                UiAutoHidePolicy.Action.KEEP_VISIBLE, decide(false, false, false, true));
    }

    @Test
    public void pausedVideoWithNoControlsUp_alsoStaysPut() {
        assertEquals(UiAutoHidePolicy.Action.KEEP_VISIBLE, decide(false, false, false, false));
    }

    // ---- transient states still wait --------------------------------------------

    @Test
    public void seekWhilePlayIsIntended_rechecks() {
        // Asked to play but not playing: seeking or stalled buffering. These end.
        assertEquals(UiAutoHidePolicy.Action.RECHECK, decide(false, true, false, true));
    }

    @Test
    public void dialogInFront_rechecksSoTheOverlayIsNotDroppedUnderIt() {
        assertEquals(UiAutoHidePolicy.Action.RECHECK, decide(true, true, true, true));
        assertEquals(UiAutoHidePolicy.Action.RECHECK, decide(false, false, true, true));
    }

    // ---- playing with nothing to hide -------------------------------------------

    @Test
    public void playingWithControlsAlreadyDown_doesNothingRatherThanRetry() {
        // Nothing to hide, so arming again could only ever repeat this same no-op.
        assertEquals(UiAutoHidePolicy.Action.KEEP_VISIBLE, decide(true, true, false, false));
    }

    // ---- the bound --------------------------------------------------------------

    @Test
    public void rechecksAreAllowedUpToTheLimitAndNoFurther() {
        assertTrue(UiAutoHidePolicy.mayRecheck(0));
        assertTrue(UiAutoHidePolicy.mayRecheck(UiAutoHidePolicy.MAX_CONSECUTIVE_RECHECKES - 1));

        assertFalse("the bound is the point: a dialog open all evening must not retry forever",
                UiAutoHidePolicy.mayRecheck(UiAutoHidePolicy.MAX_CONSECUTIVE_RECHECKES));
        assertFalse(UiAutoHidePolicy.mayRecheck(UiAutoHidePolicy.MAX_CONSECUTIVE_RECHECKES + 1));
    }

    @Test
    public void theLimitIsAtLeastASeekWorthWaitingFor() {
        // At the 3 second minimum timeout this must cover a real stall, or the bound would fire
        // during ordinary buffering and be a regression instead of a fix.
        int seconds = UiAutoHidePolicy.MAX_CONSECUTIVE_RECHECKES * 3;

        assertTrue("a stall shorter than a minute should not exhaust the budget, was " + seconds + "s",
                seconds >= 60);
    }

    // ---- the states are distinguishable, not lumped -----------------------------
    // Each of these is a case where the four inputs produce a DIFFERENT action. If decide() ever
    // collapses them, one of the cases above is passing for the wrong reason.

    @Test
    public void theInputsAreNotInterchangeable() {
        assertFalse("paused must not read as seeking",
                decide(false, false, false, true) == decide(false, true, false, true));

        assertFalse("a dialog must not read as plain playing",
                decide(true, true, true, true) == decide(true, true, false, true));

        assertFalse("controls up must matter while playing",
                decide(true, true, false, true) == decide(true, true, false, false));
    }
}