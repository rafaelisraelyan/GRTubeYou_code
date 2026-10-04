package com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tooltips;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * GRTubeYou: the half of the vote pill that was voted for has to be visibly lighter.
 *
 * <p>Why this is a source-reading test and not a Robolectric one. A rendered assertion would be
 * the better test - assert the pixel is lighter - and Robolectric is on the test classpath and
 * would allow it. It cannot run here: ten ScreensaverManagerTest cases already fail on a clean
 * tree, so a Robolectric suite in this module reports failures nobody introduced and nobody can
 * act on. ProgressColorIsAReferenceTest made the same trade for the same reason. So this checks
 * the files, and says plainly at the end what that leaves unproven.
 *
 * <p>What it checks, and why each one is worth a test:
 *
 * <ul>
 *   <li>Both halves declare the state. Asymmetric halves are invisible in code review because the
 *       two files are near-copies; only the one that was missed shows up on screen.</li>
 *   <li>The selected fill composites LIGHTER than the idle fill, over any backdrop. This is the
 *       one that can fail on a design regression, and it is arithmetic rather than a string match:
 *       "there is a selected state" says nothing about whether anybody can see it, and a colour
 *       picked by eye is exactly the kind of thing that comes out darker than what it replaced.</li>
 *   <li>Focus and pressed come BEFORE selected in the file. A selector resolves top-down and takes
 *       the first match, so this is what stops the mark from disappearing the instant it is made -
 *       the button under the D-pad is the one just pressed. It is a design decision, recorded as a
 *       test so reordering the items cannot quietly undo it.</li>
 *   <li>The flag is read from the action's own two-state index. PlayerUIController already toggles
 *       that index on press and re-syncs it from the video's like status; deriving the mark from it
 *       means the fill cannot drift from the state the rest of the app already treats as truth. A
 *       second source of truth would be the failure mode here, not a missing one.</li>
 *   <li>Both halves are cleared on the way out. Holders are recycled across every button on the
 *       row, so a lit flag that outlives the pill would light up the gear button.</li>
 * </ul>
 *
 * <p>What it does NOT check: that the lighter colour is what actually reaches the screen. That
 * needs a render, and the honest check for that is a screenshot on a set - a compile, an APK dump
 * and a resource-resolution printout have all passed here for a fill that never drew.
 */
public class VotePillSelectedStateTest {
    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";

    private static final String[] HALVES = {"grtubeyou_pill_left.xml", "grtubeyou_pill_right.xml"};

    /** Backdrops to composite over. The property has to hold for all of them, not just dark video. */
    private static final int[] BACKDROPS = {0, 32, 128, 200, 255};

    private static final String PRESENTER = "src/main/java/com/liskovsoft/smartyoutubetv2/tv/ui/"
            + "mod/leanback/playerglue/tooltips/ControlButtonPresenterSelector.java";

    @Test
    public void bothHalvesDeclareTheSelectedState() throws Exception {
        for (String half : HALVES) {
            assertNotNull(half + " has no android:state_selected item, so a vote can never light "
                            + "this half",
                    selectedItemOrNull(half));
        }
    }

    @Test
    public void selectedFillIsLighterThanIdleFill() throws Exception {
        for (String half : HALVES) {
            int selected = colourOf(half, true);
            int idle = colourOf(half, false);

            for (int backdrop : BACKDROPS) {
                double lit = luminance(composite(selected, backdrop));
                double dark = luminance(composite(idle, backdrop));

                assertTrue(String.format(Locale.ROOT,
                        "%s: the voted fill is not lighter than the idle fill. Over a backdrop of "
                                + "%d it composites to luminance %.1f against the idle fill's %.1f "
                                + "- the state exists but nothing would show. Selected is #%08X, "
                                + "idle is #%08X.",
                        half, backdrop, lit, dark, selected, idle),
                        lit > dark);
            }
        }
    }

    @Test
    public void focusAndPressedWinOverSelected() throws Exception {
        for (String half : HALVES) {
            List<Element> items = itemsOf(half);
            int selected = indexOfState(items, "state_selected");
            int focused = indexOfState(items, "state_focused");
            int pressed = indexOfState(items, "state_pressed");

            assertTrue(half + " declares no focused item, so this test cannot check anything",
                    focused >= 0);
            assertTrue(half + " declares no pressed item, so this test cannot check anything",
                    pressed >= 0);

            // A selector takes the FIRST match, so "after" is what decides the winner.
            assertTrue(half + ": state_selected sits before state_focused, so the mark would be "
                            + "hidden while the voted half is the one under the D-pad",
                    selected > focused);
            assertTrue(half + ": state_selected sits before state_pressed, so the mark would be "
                            + "hidden at the exact moment the vote is cast",
                    selected > pressed);
        }
    }

    @Test
    public void theFlagIsReadFromTheActionIndex() throws IOException {
        String source = readFile(new File(moduleDir(), PRESENTER));
        List<String> missing = new ArrayList<>();

        if (!source.contains("getIndex()")) {
            missing.add("getIndex()");
        }
        if (!source.contains("TwoStateAction.INDEX_ON")) {
            missing.add("TwoStateAction.INDEX_ON");
        }

        if (!missing.isEmpty()) {
            fail("the voted mark must be read from the action's own two-state index, which "
                    + "PlayerUIController already toggles on press and re-syncs from the video's "
                    + "like status. Missing: " + missing + ". Reading anything else means a second "
                    + "source of truth that can disagree with the rest of the app");
        }
    }

    @Test
    public void pillHalfAppliesTheFlag() throws IOException {
        String body = methodBody(readFile(new File(moduleDir(), PRESENTER)), "applyPillHalf");

        assertTrue("applyPillHalf must set the selected flag on the button view, or the state is "
                        + "declared and never drawn",
                body.contains("setSelected(voted)"));
    }

    @Test
    public void theFlagIsClearedWhenThePillGoes() throws IOException {
        String body = methodBody(readFile(new File(moduleDir(), PRESENTER)), "restoreButton");

        assertTrue("restoreButton must clear the selected flag. Holders are recycled across every "
                        + "button on the row, so a flag that outlives the pill lights up whatever "
                        + "button the holder is reused for",
                body.contains("setSelected(false)"));
    }

    // ---------------------------------------------------------------- sources

    /**
     * The {@code state_selected} item, or null if the half does not declare one.
     *
     * Null rather than an exception on purpose. This is read by two tests, and the one whose job
     * is to report a missing state must be able to say so in its own words; throwing an
     * IndexOutOfBounds out of a helper buries the reason and turns a design failure into a
     * stack-trace-shaped mystery.
     */
    private static Element selectedItemOrNull(String half) throws Exception {
        List<Element> items = itemsOf(half);
        int index = indexOfState(items, "state_selected");
        return index < 0 ? null : items.get(index);
    }

    private static List<Element> itemsOf(String half) throws Exception {
        Document doc = parse(new File(moduleDir(), "src/main/res/drawable/" + half));
        NodeList nodes = doc.getDocumentElement().getChildNodes();

        List<Element> items = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node n = nodes.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE) {
                items.add((Element) n);
            }
        }
        return items;
    }

    private static int indexOfState(List<Element> items, String state) {
        for (int i = 0; i < items.size(); i++) {
            if ("true".equals(items.get(i).getAttributeNS(ANDROID_NS, state))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The {@code android:color} literal inside one item, as a 0xAARRGGBB int, or fail.
     *
     * <p>Never a reference. {@code @color/...} cannot be resolved without a device, and a test
     * that skips when it meets one is exactly how a fill that composites darker than the idle one
     * reaches a television with a green tick beside it.
     */
    private static int colourOf(String half, boolean selected) throws Exception {
        String which = selected ? "state_selected" : "the default item";
        Element item = selected ? selectedItemOrNull(half) : defaultItem(half);

        if (item == null) {
            fail(half + " has no " + which + " item. That is reported by the other test; this one "
                    + "got here because both halves were mutated at once");
        }

        NodeList solids = item.getElementsByTagName("solid");

        if (solids.getLength() != 1) {
            fail(half + " (" + which + "): expected exactly one <solid>, found " + solids.getLength());
        }

        String raw = attribute(solids.item(0), "color");

        if (!raw.startsWith("#") || raw.length() != 9) {
            fail(half + " (" + which + "): the fill is \"" + raw + "\". This test needs a literal so "
                    + "it can do arithmetic on it; a reference would have to be skipped, which is "
                    + "how a dark-on-dark fill ships unnoticed");
        }

        return (int) Long.parseLong(raw.substring(1), 16);
    }

    private static String attribute(Node node, String name) {
        org.w3c.dom.NamedNodeMap attrs = node.getAttributes();
        org.w3c.dom.Attr withNs = (org.w3c.dom.Attr) attrs.getNamedItemNS(ANDROID_NS, name);
        return withNs != null ? withNs.getValue() : attrs.getNamedItem(name).getNodeValue();
    }

    /** The trailing catch-all {@code <item>}, the one with no state attribute at all. */
    private static Element defaultItem(String half) throws Exception {
        List<Element> items = itemsOf(half);
        return items.get(items.size() - 1);
    }

    private static Document parse(File f) throws Exception {
        assertTrue("cannot find " + f.getAbsolutePath() + " - run from the smarttubetv module",
                f.isFile());
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder().parse(f);
    }

    /** The body of a method, from its signature to the next method at the same indentation. */
    private static String methodBody(String source, String name) {
        int start = source.indexOf(name + "(ActionViewHolder");
        if (start < 0) {
            fail("no method " + name + "(ActionViewHolder) in the presenter");
        }

        int next = source.indexOf("\n        private ", start + name.length());
        return next < 0 ? source.substring(start) : source.substring(start, next);
    }

    private static String readFile(File f) throws IOException {
        assertTrue("cannot find " + f.getAbsolutePath() + " - run from the smarttubetv module",
                f.isFile());
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    // ----------------------------------------------------------------- colour

    /** Straight (non-premultiplied) source-over of a 0xAARRGGBB colour onto a grey backdrop. */
    private static int composite(int argb, int backdrop) {
        double alpha = ((argb >>> 24) & 0xFF) / 255.0;
        int result = 0;
        for (int shift : new int[]{16, 8, 0}) {
            int channel = (argb >>> shift) & 0xFF;
            result |= (int) Math.round(alpha * channel + (1 - alpha) * backdrop) << shift;
        }
        return result;
    }

    private static double luminance(int argb) {
        return 0.299 * ((argb >>> 16) & 0xFF)
                + 0.587 * ((argb >>> 8) & 0xFF)
                + 0.114 * (argb & 0xFF);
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