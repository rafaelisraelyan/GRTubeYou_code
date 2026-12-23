package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

/**
 * GRTubeYou: how many times the player may try to fix itself before it stops and says so.
 *
 * <p>Pure on purpose, so it can be tested by execution rather than by reading. Everything it decides
 * is an int in and an enum out.
 *
 * <p>Why it exists. In a bug report log, with no network at all:
 *
 * <pre>
 *   02:28:19  VideoInfoService: Can't get video info. videoId: JV7r8yV_eGg
 *   02:28:19  ErrorFixerController: Probably no internet connection
 *   02:28:19  VideoLoaderController: Reloading the video...
 *   02:28:20  PlayerUIController: Arming ui auto-hide in 3 sec (recheck 0)...
 *   02:28:25  VideoInfoService: Can't get video info. videoId: JV7r8yV_eGg
 *   02:28:26  VideoLoaderController: Reloading the video...
 *   ... every six seconds, for minutes
 * </pre>
 *
 * <p>Nothing crashed and nothing threw. The player simply never stopped trying, and the viewer was
 * left with a screen that appeared to hang, and no error saying why. A fix that cannot succeed -
 * there is no network - was being attempted without bound.
 *
 * <p>Retries are shared across reloads until playback stabilizes or the video changes.
 */
public final class PlaybackRecoveryPolicy {
    /**
     * What to do about a recovery attempt.
     */
    public enum Action {
        /** Try the fix again. This is what happened every six seconds before. */
        RETRY,
        /** Stop trying. Leave the player be - it is already showing the error to the viewer. */
        GIVE_UP
    }

    /**
     * Attempts before giving up.
     *
     * <p>Three, and the reasoning is that the three attempts are not the same attempt: the first
     * reload re-reads the video, the second switches the internal client, the third changes the
     * network stack. Each is a different lever, and by the fourth there is no lever left that has
     * not already been pulled. A higher number buys nothing but a longer wait before admitting
     * defeat.
     */
    public static final int MAX_ATTEMPTS = 3;

    static final class Budget {
        private static final long STABLE_MS = 30_000;
        private String videoId;
        private int attempts;
        private long playingSince = -1;
        private long startPosition;

        void open(String id) {
            // Reload dispatches onNewVideo even when the video has not changed.
            if (id != null && !id.isEmpty() && !id.equals(videoId)) {
                attempts = 0;
                videoId = id;
            }
            playingSince = -1;
        }

        void playing(long now, long position) {
            if (playingSince < 0) {
                playingSince = now;
                startPosition = position;
            }
        }

        void interrupted(long now, long position) {
            if (playingSince >= 0 && now - playingSince >= STABLE_MS && position > startPosition) {
                attempts = 0;
            }
            playingSince = -1;
        }

        boolean tryAcquire() {
            if (!mayRetry(attempts)) {
                return false;
            }
            attempts++;
            return true;
        }

        int attempts() {
            return attempts;
        }
    }

    private PlaybackRecoveryPolicy() {
    }

    /**
     * @param attemptsSoFar how many recovery attempts have already been made for this video
     */
    public static Action decide(int attemptsSoFar) {
        // >= rather than ==: a counter that somehow overran must still stop, not loop.
        return attemptsSoFar >= MAX_ATTEMPTS ? Action.GIVE_UP : Action.RETRY;
    }

    /** Whether one more attempt is allowed. The same rule as {@link #decide(int)}, as a question. */
    public static boolean mayRetry(int attemptsSoFar) {
        return decide(attemptsSoFar) == Action.RETRY;
    }
}