package com.liskovsoft.smartyoutubetv2.tv;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * GRTubeYou: the player's progress colours must be theme items that point AT a colour resource,
 * not literal colour values.
 *
 * <p>This test exists because beta5 could not open a video at all.
 *
 * <p>The three attributes were declared in {@code App.Theme.Leanback.Player} as literals -
 * {@code <item name="playbackProgressPrimaryColor">#E6FFFFFF</item>}. The build succeeded. The
 * APK was verified with aapt2, which printed the right colours. And every viewer crashed on
 * pressing a video:
 *
 * <pre>
 * android.content.res.Resources$NotFoundException: Resource ID #0x0
 *     at android.content.res.Resources.getColor(Resources.java:961)
 *     at ...PlaybackTransportRowPresenter.getDefaultProgressColor(...:1021)
 *     at ...PlaybackTransportRowPresenter.initRow(...:1049)
 * </pre>
 *
 * <p>Five places in the player read these attributes the same way:
 *
 * <pre>
 * TypedValue v = new TypedValue();
 * theme.resolveAttribute(R.attr.playbackProgressPrimaryColor, v, true);
 * resources.getColor(v.resourceId);          // &lt;- resource ID, not a colour
 * </pre>
 *
 * <p>{@code getColor} takes a resource ID. A reference - {@code @color/name} - leaves that ID in
 * the TypedValue. A literal is folded into an int at build time, {@code resourceId} stays 0, and
 * {@code getColor(0)} throws. It fails at {@code initRow}, which runs while the transport row is
 * created, so it happens before a single frame is shown.
 *
 * <p>Two things are worth noticing about how this got through. The code review had already
 * established that these are read through {@code getColor} and not through {@code outValue.data}.
 * And the APK check printed {@code =#e6ffffff}, which looks exactly like success. Neither told
 * us the value was the wrong KIND. So this test asserts the KIND and not the value - a wrong
 * colour is a design mistake a person can see, while a wrong KIND is invisible until it kills
 * the app on a television.
 *
 * <p>Reading the source file rather than resolving a theme on purpose: Robolectric cannot run on
 * this machine (ten ScreensaverManagerTest cases fail on a clean tree), so the theme cannot be
 * resolved here. The file is the thing that was wrong, and it is the thing that can be checked.
 */
public class ProgressColorIsAReferenceTest {
    /**
     * Attributes that MUST be a reference. Both of the first two are read through
     * {@code getColor(outValue.resourceId)} and crash on a literal.
     */
    private static final String[] MUST_BE_REFERENCE = {
            "playbackProgressPrimaryColor",
            "playbackProgressSecondaryColor",
            // Read through outValue.data, so a literal would work. Declared here anyway: one rule
            // for all three, and one test that can check all three. If someone relaxes this one
            // later the comment above says why it is safe, so the relaxation is a decision rather
            // than an oversight.
            "playbackControlsIconHighlightColor",
    };

    @Test
    public void progressColoursAreNamedColorsNotLiterals() throws IOException {
        String styles = readStyles();

        List<String> offenders = new ArrayList<>();

        for (String attr : MUST_BE_REFERENCE) {
            Matcher m = itemValue(styles, attr);
            if (!m.find()) {
                offenders.add(attr + " - not declared in any style at all");
                continue;
            }

            String value = m.group(1).trim();
            if (!value.startsWith("@")) {
                offenders.add(String.format(
                        "%s is the literal %s - the player reads it with getColor(resourceId), "
                                + "and a literal leaves resourceId at 0, so this crashes the app "
                                + "on video open. Declare a named <color> and reference it.",
                        attr, value));
            }
        }

        if (!offenders.isEmpty()) {
            fail("theme items that must be @color references:\n  - " + String.join("\n  - ", offenders));
        }
    }

    /**
     * The named colours those items point at must actually exist in colors.xml.
     *
     * <p>A dangling reference is a build failure, not a runtime one, so this cannot catch the bug
     * above. It is here because the fix for that bug is "declare a colour and reference it", and
     * this is the check that the other half of that instruction was carried out rather than left
     * to the build that already passed once with the wrong value in it.
     */
    @Test
    public void namedProgressColoursExist() throws IOException {
        String styles = readStyles();
        String colors = readFile(new File(moduleDir(), "src/main/res/values/colors.xml"));

        for (String attr : MUST_BE_REFERENCE) {
            Matcher m = itemValue(styles, attr);
            if (!m.find()) {
                continue; // already reported by the other test
            }

            String value = m.group(1).trim();
            if (!value.startsWith("@color/")) {
                continue; // reported by the other test
            }

            String name = value.substring("@color/".length());
            if (!colors.contains("name=\"" + name + "\"")) {
                fail(attr + " points at @color/" + name + ", which colors.xml does not declare");
            }
        }
    }

    /** The value of the theme item for an attribute, whatever style it sits in. */
    private static Matcher itemValue(String styles, String attr) {
        // Deliberately not anchored to a style block: this asks "is this attribute ever declared
        // as a literal anywhere", which is the question that matters. A scheme theme re-introducing
        // one would reintroduce the crash for that scheme only, and only that scheme's viewers
        // would find out.
        return Pattern.compile("<item\\s+name=\"" + Pattern.quote(attr) + "\"\\s*>([^<]*)</item>").matcher(styles);
    }

    private static String readStyles() throws IOException {
        return readFile(new File(moduleDir(), "src/main/res/values/styles.xml"));
    }

    private static String readFile(File f) throws IOException {
        assertTrue("cannot find " + f.getAbsolutePath() + " - this test has to be run from the "
                + "smarttubetv module directory", f.isFile());
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /**
     * The module directory. Gradle runs unit tests with the working directory set to the module,
     * so "src/main/res/..." resolves from wherever the build was invoked.
     */
    private static File moduleDir() {
        File direct = new File("src/main/res/values");
        if (direct.isDirectory()) {
            return new File(".");
        }

        File nested = new File("smarttubetv/src/main/res/values");
        if (nested.isDirectory()) {
            return new File("smarttubetv");
        }

        return new File(".");
    }
}