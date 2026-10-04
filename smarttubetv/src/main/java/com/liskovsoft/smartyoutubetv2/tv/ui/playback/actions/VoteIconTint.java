package com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions;

import android.content.Context;
import android.util.TypedValue;

import androidx.core.content.ContextCompat;

import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * GRTubeYou: the colour a voted thumb turns.
 *
 * <p>Two requirements that pull against each other. The colour has to come from the scheme the
 * viewer picked, because that is the one thing they chose. And a vote has to be unmistakable on a
 * dark overlay, which a scheme colour is not obliged to be.
 *
 * <p>The measured scheme accents:
 *
 * <pre>
 *   Red, Red-grey   #E52D27   luminance  99   the red the request was about
 *   Blue            #33B5E5   luminance 148
 *   default / OLED   #0096a6   luminance 107
 *   Grey            #282828   luminance  40   invisible on a dark scrim
 * </pre>
 *
 * <p>So the rule is not a hand-picked cutoff. An accent is used if it is at least as visible as
 * the red we would otherwise fall back to - luminance >= that red's luminance. The fallback
 * therefore defines the floor, which means the floor cannot drift away from the colour it exists
 * to replace, and Grey is the only scheme it catches.
 *
 * <p>Why not simply reuse the highlight colour. {@code playbackControlsIconHighlightColor} is the
 * right value for a two-state button generically and is deliberately near-white here
 * ({@code #B3FFFFFF}, see the theme) because the player's brief is white and grey. It was already
 * tinting the thumb on every vote - on a white icon a 70%-white tint is invisible, which is
 * exactly why nobody had noticed the mechanism working.
 *
 * <p>Nothing here is new state. The vote flag is the action's own two-state index:
 * {@code PlayerUIController} toggles it on press and re-syncs it from the video's like status,
 * {@code TwoStateAction} keeps the two halves mutually exclusive, and {@code MultiAction.setIndex}
 * swaps in the tinted bitmap. This class only decides what colour to tint with.
 */
public final class VoteIconTint {
    private VoteIconTint() {
    }

    /**
     * The colour to tint a cast vote with: the scheme's accent where that is visible enough, and
     * the brand red everywhere else.
     */
    public static int resolve(Context context) {
        return choose(accentOf(context), fallbackOf(context));
    }

    /**
     * Pure: pick between the scheme's accent and the fallback red.
     *
     * <p>Split out from {@link #resolve} so the decision can be tested against every known scheme
     * without an Android runtime - the same reason {@link #luminance} is pure.
     *
     * @param accent      the scheme accent, any colour
     * @param fallbackRed the colour to use when the accent is too dark to read
     */
    public static int choose(int accent, int fallbackRed) {
        return luminance(accent) >= luminance(fallbackRed) ? accent : fallbackRed;
    }

    /**
     * Rec. 601 luma, the weighting leanback's own helpers use.
     *
     * <p>Luma rather than HSV value on purpose. What matters here is how much light the colour
     * adds against a near-black scrim, and the green-weighted luma is a closer stand-in for that
     * than "is the top channel high" - which would let a saturated blue like #0000FF through as
     * bright when it reads as almost black.
     */
    public static double luminance(int argb) {
        return 0.299 * ((argb >>> 16) & 0xFF)
                + 0.587 * ((argb >>> 8) & 0xFF)
                + 0.114 * (argb & 0xFF);
    }

    /**
     * The active scheme's accent, or the fallback if the theme cannot answer.
     *
     * <p>{@code resolveAttribute(..., true)} then {@code data} is how leanback's
     * {@code ActionHelpers} reads the neighbouring attribute, so the same shape is used here
     * rather than a second, differently-behaved way of asking a theme for a colour.
     */
    private static int accentOf(Context context) {
        TypedValue outValue = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.colorAccent, outValue, true)) {
            return outValue.data;
        }

        return ContextCompat.getColor(context, R.color.semi_red);
    }

    private static int fallbackOf(Context context) {
        return ContextCompat.getColor(context, R.color.semi_red);
    }
}
