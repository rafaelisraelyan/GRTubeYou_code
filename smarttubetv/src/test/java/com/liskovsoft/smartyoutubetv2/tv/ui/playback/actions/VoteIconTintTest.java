package com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions;

import static com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions.VoteIconTint.choose;
import static com.liskovsoft.smartyoutubetv2.tv.ui.playback.actions.VoteIconTint.luminance;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * GRTubeYou: the colour a cast vote tints the thumb with.
 *
 * <p>These are executable tests rather than source-reading ones, and that is possible only because
 * the decision was deliberately written as pure functions - {@link VoteIconTint#choose} and
 * {@link VoteIconTint#luminance} take colours and return answers, so every scheme's outcome can be
 * checked on a JVM with no Android runtime. The alternative in this module is the approach
 * ProgressColorIsAReferenceTest is forced into, and it cannot tell a working feature from a dead
 * one.
 *
 * <p>The values below are the real scheme accents, read out of the theme definitions. They are
 * written into the test on purpose rather than resolved from resources: a test that read the same
 * resource the code reads would agree with the code no matter what either of them said. The one
 * exception is {@link #theFallbackRedIsTheColourTheTestAssumes()}, which exists precisely to catch
 * that coupling - see its comment.
 */
public class VoteIconTintTest {
    private static final int RED = 0xFFE52D27;      // semi_red, Red and Red-grey schemes
    private static final int BLUE = 0xFF33B5E5;     // Blue schemes
    private static final int TEAL = 0xFF0096A6;     // default and OLED schemes
    private static final int GREY = 0xFF282828;     // Grey scheme
    // Eight digits, because #B3FFFFFF is already AARRGGBB: alpha B3 is the 70%, and the three
    // colour bytes are already FF. Prefixing another FF here made a ten-digit literal, which does
    // not compile - and had it compiled it would have been a different colour from the one the
    // old tint actually was, so this test would have been asserting against nothing.
    private static final int WHITE_70 = 0xB3FFFFFF; // grtubeyou_player_icon_highlight, the old tint

    @Test
    public void luminanceMatchesRec601() {
        assertEquals(255.0, luminance(0xFFFFFFFF), 0.001);
        assertEquals(0.0, luminance(0xFF000000), 0.001);

        // The primaries, at 0.299 / 0.587 / 0.114 of full scale. Written out because the weighting
        // is the thing being tested and "looks about right" is not a check: a plain per-channel
        // average would put green at 85 instead of 150 and red at 85 instead of 76, and green is
        // 59% of the luma, so that difference decides real comparisons.
        assertEquals(255 * 0.299, luminance(0xFFFF0000), 0.001); //  76.2
        assertEquals(255 * 0.587, luminance(0xFF00FF00), 0.001); // 149.7
        assertEquals(255 * 0.114, luminance(0xFF0000FF), 0.001); //  29.1

        // And the ordering, which is what every decision in this class rests on: a green is far
        // brighter than a blue of the same saturation, even though both are "fully saturated".
        assertTrue(luminance(0xFF00FF00) > luminance(0xFF0000FF));
        assertTrue(luminance(0xFFFF0000) > luminance(0xFF0000FF));
    }

    @Test
    public void redSchemeKeepsItsAccent() {
        assertEquals(RED, choose(RED, RED));
    }

    @Test
    public void blueAndDefaultSchemesKeepTheirAccents() {
        assertEquals(BLUE, choose(BLUE, RED));
        assertEquals(TEAL, choose(TEAL, RED));
    }

    /**
     * The one scheme this rule exists for. #282828 on a near-black scrim is a contrast ratio around
     * 2:1 - the thumb would go dark exactly when it is meant to announce itself.
     */
    @Test
    public void greySchemeFallsBackToRed() {
        assertEquals(RED, choose(GREY, RED));
    }

    /**
     * The boundary is the fallback's own luminance, not a constant someone picked. Pinning it here
     * means a future edit to the rule has to be a deliberate change to this test.
     */
    @Test
    public void theDecisionIsRelativeToTheFallbackNotAnAbsoluteCutoff() {
        int floor = (int) Math.floor(luminance(RED)); // 99
        int justUnder = greyAt(floor);
        int justOver = greyAt(floor + 1);            // 100

        assertEquals("a grey exactly at the fallback's luma is still below it, because the "
                        + "fallback's luma is not a whole number",
                RED, choose(justUnder, RED));
        assertEquals(justOver, choose(justOver, RED));

        // And the threshold really IS the fallback's luma rather than a constant. Lower the
        // fallback below the accent and the same accent that the brand red rejected is now
        // accepted - identical accent, different fallback, different answer, which is the whole
        // claim of "relative to the fallback". (The direction matters: a BRIGHTER fallback is
        // stricter, not looser. Getting that backwards is easy and looks plausible.)
        assertEquals(RED, choose(GREY, RED));            // rejected by the red
        assertEquals(GREY, choose(GREY, greyAt(30)));    // accepted by something darker than it
    }

    /** A grey whose luma is exactly {@code v}: the weights sum to 1, so all three channels at v
     *  give luma v. Building it channel-by-channel instead would not - see the note below. */
    private static int greyAt(int v) {
        return 0xFF000000 | (v << 16) | (v << 8) | v;
    }

    /**
     * The old tint. Kept as a test because it is the reason this class exists, and asserting it
     * stops anyone reintroducing it by accident: it is brighter than the red, so every rule here
     * would happily keep it, and it is the value that made the feature invisible.
     */
    @Test
    public void theOldNearWhiteTintWouldPassEveryRuleAndIsStillWrong() {
        assertTrue("this is the point: the old tint is bright, so brightness alone cannot judge it",
                luminance(WHITE_70) > luminance(RED));
    }

    // ------------------------------------------------------------------ wiring

    /**
     * The pure tests above pass whether or not anything calls them.
     *
     * <p>This is the same failure as the lit-half pill: a rule written, a resource declared, a
     * selector with the right state, and nothing ever asking - and every one of those reads as
     * done. So the call sites are checked too.
     */
    @Test
    public void bothVoteActionsTintWithTheSchemeAccent() throws IOException {
        for (String action : new String[]{"ThumbsUpAction.java", "ThumbsDownAction.java"}) {
            String source = read(new File(moduleDir(), "src/main/java/com/liskovsoft/"
                    + "smartyoutubetv2/tv/ui/playback/actions/" + action));

            assertTrue(action + " does not pass a tint colour, so it keeps the invisible "
                            + "near-white default",
                    source.contains("VoteIconTint.resolve(context)"));
            assertTrue(action + " no longer selects the five-argument constructor, so the colour "
                            + "is being passed to the wrong overload",
                    source.contains("VoteIconTint.resolve(context), false"));
        }
    }

    /**
     * The fallback the tests assume is {@code #E52D27}, and it has to stay that colour.
     *
     * <p>Every decision in this file is "as bright as the red". If someone redefines
     * {@code semi_red} - to a darker brand red, say - the floor moves with it and the tests would
     * quietly start asserting against a colour the test file does not contain. The rule survives;
     * the meaning does not. This is the check that keeps the two together.
     */
    @Test
    public void theFallbackRedIsTheColourTheTestAssumes() throws IOException {
        String colors = read(new File(moduleDir(), "src/main/res/values/colors.xml"));

        if (!colors.contains("name=\"semi_red\"")) {
            // Declared in a sibling module, which is where it lives today.
            colors = read(new File(moduleDir(), "../common/src/main/res/values/colors.xml"));
        }

        if (!colors.contains("#E52D27")) {
            fail("semi_red is no longer #E52D27. This test hard-codes that value as the legibility "
                    + "floor, because resolving the resource here would make the test agree with "
                    + "the code whatever both were changed to. Update RED in this file in the same "
                    + "commit.");
        }
    }

    // ----------------------------------------------------------------- sources

    private static String read(File f) throws IOException {
        assertTrue("cannot find " + f.getAbsolutePath()
                + " - run the tests from the smarttubetv module directory", f.isFile());
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** The module directory. Gradle runs unit tests from the module, so "src/..." resolves. */
    private static File moduleDir() {
        if (new File("src/main/res/drawable").isDirectory()) {
            return new File(".");
        }
        if (new File("smarttubetv/src/main/res/drawable").isDirectory()) {
            return new File("smarttubetv");
        }
        return new File(".");
    }
}
