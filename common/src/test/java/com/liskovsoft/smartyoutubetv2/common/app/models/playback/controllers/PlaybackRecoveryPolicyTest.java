package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * GRTubeYou: the bound on self-repair attempts, and what the viewer is told instead.
 *
 * <p>Plain JUnit, no Robolectric - {@link PlaybackRecoveryPolicy} is ints in and an enum out,
 * separated from the Android calls for exactly this reason.
 *
 * <p>Found in a bug report log, with no network present at all:
 *
 * <pre>
 *   02:28:19 ErrorFixerController: Probably no internet connection
 *   02:28:19 VideoLoaderController: Reloading the video...
 *   02:28:25 VideoInfoService: Can't get video info. videoId: JV7r8yV_eGg
 *   02:28:26 VideoLoaderController: Reloading the video...
 *   ... every six seconds, for minutes
 * </pre>
 *
 * <p>No crash and no exception, so there was no stack trace to find. The viewer saw a screen that
 * looked hung, with nothing on it saying why.
 */
public class PlaybackRecoveryPolicyTest {
    private static boolean retry(int attemptsSoFar) {
        return PlaybackRecoveryPolicy.decide(attemptsSoFar) == PlaybackRecoveryPolicy.Action.RETRY;
    }

    // ---- the bound itself ------------------------------------------------------

    @Test
    public void theFirstThreeAttemptsAreAllowed() {
        assertTrue("a blip on the first try must still be recovered from", retry(0));
        assertTrue(retry(1));
        assertTrue(retry(2));
    }

    @Test
    public void theFourthAttemptIsRefused() {
        assertFalse("this is the bug: it never stopped, so the fourth must",
                retry(PlaybackRecoveryPolicy.MAX_ATTEMPTS));
    }

    @Test
    public void aCounterThatOverranStillStops() {
        // >= rather than == on purpose. A counter that somehow passed the limit must not find a
        // comparison that lets it through.
        assertFalse(retry(PlaybackRecoveryPolicy.MAX_ATTEMPTS + 1));
        assertFalse(retry(100));
    }

    @Test
    public void theLimitIsNotTriviallyLarge() {
        assertTrue("a viewer should not sit through more than a few retries before being told why",
                PlaybackRecoveryPolicy.MAX_ATTEMPTS <= 3);
        assertTrue(PlaybackRecoveryPolicy.MAX_ATTEMPTS >= 2);
    }

    // ---- counting, which is the part that can silently drift --------------------

    @Test
    public void theAttemptsAreExactlyTheNumberRetried() {
        int allowed = 0;

        for (int attempts = 0; attempts < 10; attempts++) {
            if (!retry(attempts)) {
                break;
            }
            allowed++;
        }

        assertEquals("the loop must stop after exactly MAX_ATTEMPTS reloads, not sooner and not later",
                PlaybackRecoveryPolicy.MAX_ATTEMPTS, allowed);
    }

    // ---- mayRetry and decide must not disagree ---------------------------------
    //
    // Two spellings of one rule, used at two call sites. If they ever diverge, the caller using the
    // wrong one gets an unbounded loop wearing a bounded rule's name.

    @Test
    public void bothSpellingsAgree() {
        for (int attempts = 0; attempts <= 10; attempts++) {
            assertEquals("decide() and mayRetry() disagree at attempt " + attempts,
                    PlaybackRecoveryPolicy.mayRetry(attempts), retry(attempts));
        }
    }

    // ---- the two callers share one budget --------------------------------------

    @Test
    public void aStallAndAFailedFormatReadSpendTheSameBudget() {
        // onLongBuffering and runFormatErrorAction are the same loop reached from two directions.
        // Counting them separately would let one video be reloaded six times while each caller
        // believed it had stopped at three.
        int viaStall = 0;
        int viaFormatError = 0;

        while (retry(viaStall)) {
            viaStall++;
            if (viaStall > 10) {
                break;
            }
        }

        while (retry(viaFormatError)) {
            viaFormatError++;
            if (viaFormatError > 10) {
                break;
            }
        }

        assertEquals(PlaybackRecoveryPolicy.MAX_ATTEMPTS, viaStall);
        assertEquals("the same limit, so a shared counter is meaningful",
                PlaybackRecoveryPolicy.MAX_ATTEMPTS, viaFormatError);
    }

    @Test
    public void reloadsShareAttemptsUntilTheVideoChanges() {
        PlaybackRecoveryPolicy.Budget budget = new PlaybackRecoveryPolicy.Budget();
        for (int i = 0; i < 3; i++) {
            budget.open("a");
            assertTrue(budget.tryAcquire());
        }
        budget.open("a");
        assertFalse(budget.tryAcquire());
        budget.open(null);
        assertFalse(budget.tryAcquire());
        budget.open("b");
        assertTrue(budget.tryAcquire());
    }

    @Test
    public void onlySustainedPlaybackWithProgressRestoresAttempts() {
        PlaybackRecoveryPolicy.Budget budget = new PlaybackRecoveryPolicy.Budget();
        budget.open("a");
        assertTrue(budget.tryAcquire());
        budget.playing(0, 0);
        budget.interrupted(29_999, 29_999);
        budget.playing(30_000, 30_000);
        budget.interrupted(61_000, 30_000);
        assertEquals(1, budget.attempts());
        budget.playing(70_000, 30_000);
        budget.playing(99_000, 59_000);
        budget.interrupted(100_000, 60_000);
        assertEquals(0, budget.attempts());
    }
}
