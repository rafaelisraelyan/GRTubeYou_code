package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

/**
 * GRTubeYou: what the player's overlay auto-hide timer should do when it fires.
 *
 * <p>This is a pure decision on purpose. The bug it replaces was found in a user's bug report log
 * and was only visible as arithmetic: the handler re-armed itself, dead on time, every 3.000
 * seconds for twenty-four minutes - 475 times - because the video sat paused. A user log of 1495
 * lines was 952 lines of that one loop, which is why the report had to be dug through to find
 * anything at all.
 *
 * <p>The old shape was one boolean test with an unconditional retry:
 *
 * <pre>
 *     if (isPlaying &amp;&amp; !isDialogShown) {
 *         if (isControlsShown) showOverlay(false);
 *     } else {
 *         // in seeking state? doing recheck...
 *         enableUiAutoHideTimeout();
 *     }
 * </pre>
 *
 * <p>The comment names the state it was written for - seeking - but the condition it actually
 * tests also covers <em>paused</em>, which is not a transient state at all. A pause can last
 * hours; the retry cannot tell the difference, so it retried for hours. Nothing observed the
 * difference, because the loop looks correct while it is doing its job: it is the retry that is
 * the entire feature.
 *
 * <p>{@link #MAX_CONSECUTIVE_RECHECKES} is the second half of the fix, and it matters on its own.
 * Even the states that genuinely are transient - a dialog left open, a seek over a stalled
 * network - have no end the timer can see. A bound turns an unbounded retry into a bounded one,
 * and the state it gives up in is the one where giving up is invisible: the overlay simply stays
 * visible, which is what a paused viewer wants to see anyway.
 */
public final class UiAutoHidePolicy {
    /**
     * What to do when the timer fires.
     */
    public enum Action {
        /** Playing with no dialog in front and the controls up: this is the one case that hides. */
        HIDE_OVERLAY,
        /**
         * Leave the overlay alone and arm nothing. The overlay stays exactly as it is until
         * something re-arms the timer - playback resuming, the controls being shown again, a key
         * press.
         */
        KEEP_VISIBLE,
        /**
         * The state was expected to end on its own (a dialog is up, or playback is stalled mid
         * seek). Look again shortly - but only while {@link #MAX_CONSECUTIVE_RECHECKES} allows it.
         */
        RECHECK
    }

    /**
     * How many times in a row the timer may re-arm itself before it gives up.
     *
     * <p>At the shortest timeout the app allows (3 seconds) this is a minute and a half of grace,
     * which is far longer than any dialog or seek needs. The cost of hitting it is that the
     * overlay stays up until the viewer touches something - and on a paused video that is what
     * they would have got anyway.
     */
    public static final int MAX_CONSECUTIVE_RECHECKES = 30;

    private UiAutoHidePolicy() {
    }

    /**
     * @param isPlaying        the engine is actually rendering frames
     * @param isPlayWhenReady  playback is not switched off - so a non-playing engine is stalling,
     *                         seeking or buffering rather than paused
     * @param isDialogShown    a modal dialog of ours is in front of the player
     * @param isControlsShown  the player's own controls are up
     */
    public static Action decide(boolean isPlaying, boolean isPlayWhenReady, boolean isDialogShown,
                                boolean isControlsShown) {
        if (isPlaying && !isDialogShown) {
            // Playing with nothing of ours on top. Controls up is the only case worth hiding;
            // with them already down there is nothing to do and nothing to wait for.
            return isControlsShown ? Action.HIDE_OVERLAY : Action.KEEP_VISIBLE;
        }

        if (isDialogShown) {
            // A dialog of ours is in front. Hiding the overlay now would drop it out from under
            // the dialog, and the overlay is exactly what puts the focus ring back when the
            // dialog closes. Bounded by MAX_CONSECUTIVE_RECHECKES because a dialog left open all
            // evening is not a state the timer can wait out.
            return Action.RECHECK;
        }

        if (!isPlayWhenReady) {
            // THE FIX. Paused. The old code took this branch too and re-armed, which is why a
            // paused video produced 475 timer restarts. A pause has no end the timer can observe,
            // so it must not be treated as something to wait for.
            return Action.KEEP_VISIBLE;
        }

        // Asked to play, not playing: seeking or stalled buffering. These do end, so waiting is
        // right - and bounded, because a network that never recovers does not.
        return Action.RECHECK;
    }

    /**
     * Whether one more re-arm is allowed. {@code consecutiveRechecks} counts what has already
     * happened since something last armed the timer from outside the handler.
     */
    public static boolean mayRecheck(int consecutiveRechecks) {
        return consecutiveRechecks < MAX_CONSECUTIVE_RECHECKES;
    }
}