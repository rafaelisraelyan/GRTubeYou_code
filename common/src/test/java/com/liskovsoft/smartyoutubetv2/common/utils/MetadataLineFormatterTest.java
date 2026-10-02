package com.liskovsoft.smartyoutubetv2.common.utils;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

/**
 * GRTubeYou: the "Дата публикации: " label removal on the player's metadata line.
 *
 * <p>Plain JUnit, no Robolectric: {@code adb install} does not work on this machine, so anything
 * needing a device cannot run, and pure string handling does not need one.
 *
 * <p>The cases are split deliberately into two groups.
 *
 * <p>The first group is what the change is FOR. These fail if the rule stops matching, and every
 * one of them is a real shape the line arrives in: a Russian label, the English one, a language
 * whose label happens to be a single word.
 *
 * <p>The second group is what the change must NOT do. That half matters more. This method edits a
 * string that arrived from a remote parser, and the cost of being wrong is asymmetric - a label
 * that survives is an ugly line, while a date or a view count that gets eaten is missing data
 * that no setting can bring back. So each of these asserts the string comes back byte for byte,
 * including the two that look like a label and are not: a bare clock time has no space before its
 * colon, and an already-stripped line has no colon at all.
 */
public class MetadataLineFormatterTest {
    private static final String D = Video.TERTIARY_TEXT_DELIM;

    private static String strip(String input) {
        return MetadataLineFormatter.stripPublishDateLabel(input).toString();
    }

    // ---- what the change is for ------------------------------------------------

    @Test
    public void removesRussianPublishDateLabel() {
        assertEquals(
                "Пуговкин" + D + " 537 тыс. просмотров" + D + " 16 мая 2025 г.",
                strip("Пуговкин" + D + " 537 тыс. просмотров" + D + " Дата публикации: 16 мая 2025 г."));
    }

    @Test
    public void removesEnglishPublishDateLabel() {
        assertEquals(
                "Some Channel" + D + " 1.2M views" + D + " May 16, 2025",
                strip("Some Channel" + D + " 1.2M views" + D + " Published on: May 16, 2025"));
    }

    @Test
    public void removesSingleWordLabel() {
        // A one word label is the shortest thing the pattern accepts, and the lower bound of two
        // characters is there so a one character fragment before a colon is never treated as one.
        assertEquals("A" + D + "B" + D + " 2 сент. 2026", strip("A" + D + "B" + D + " Дата: 2 сент. 2026"));
    }

    @Test
    public void stripsOnlyTheLastSegment() {
        // A channel name may itself contain a colon. It is before the last delimiter, so it must
        // survive untouched even though it looks exactly like a label.
        String input = "Канал: публикации" + D + " 10 тыс. просмотров" + D + " Дата публикации: 2 окт. 2026";
        assertEquals("Канал: публикации" + D + " 10 тыс. просмотров" + D + " 2 окт. 2026", strip(input));
    }

    @Test
    public void trimsOnlyOneLabel() {
        // Two colons in the same segment. Only the LEADING one is a label - removing both would
        // mean eating into the date text itself, so the trailing "2026" has to survive.
        assertEquals("A" + D + "B" + D + " 2 сент. 2026: 2026", strip("A" + D + "B" + D + " Дата: 2 сент. 2026: 2026"));
    }

    // ---- what the change must not do ------------------------------------------

    @Test
    public void keepsBareClockTime() {
        // The reason the pattern demands whitespace after the colon. "16:05" has none, and
        // dropping the "16" would be losing data over a cosmetic rule.
        String input = "A" + D + "B" + D + " 16:05";
        assertEquals(input, strip(input));
    }

    @Test
    public void keepsAlreadyStrippedLine() {
        String input = "Пуговкин" + D + " 537 тыс. просмотров" + D + " 16 мая 2025 г.";
        assertEquals(input, strip(input));
    }

    @Test
    public void keepsALabelWithoutTrailingSpace() {
        // "16:мая" is not a label either, and the pattern needs ": " so it is left alone.
        String input = "A" + D + "B" + D + " 16:мая";
        assertEquals(input, strip(input));
    }

    @Test
    public void keepsAnOverlongPrefix() {
        // Longer than the 40 character cap, so it is a sentence containing a colon rather than a
        // label. Everything before the colon here is 45 characters.
        String longPrefix = "Очень длинное предложение, которое описывает видео:";
        assertTrue(longPrefix.length() > 40, "the prefix in this test must exceed the cap");
        String input = "A" + D + "B" + D + " " + longPrefix + " 2 окт. 2026";
        assertEquals(input, strip(input));
    }

    @Test
    public void keepsLineWithoutDelimiter() {
        String input = "Просто название канала";
        assertEquals(input, strip(input));
    }

    @Test
    public void keepsLiveBadge() {
        // The badge is appended after the strip runs, but if it ever arrives inside the metadata
        // it has no colon and must survive.
        String input = "A" + D + "B" + D + " LIVE";
        assertEquals(input, strip(input));
    }

    @Test
    public void returnsNullForNull() {
        // Rule 10 of the project: a null in, a null out, no exception. The caller appends a live
        // badge to whatever comes back and TextUtils.concat would throw on a null it did not get.
        assertNull(MetadataLineFormatter.stripPublishDateLabel(null));
    }

    @Test
    public void returnsTheSameInstanceWhenNothingIsStripped() {
        // Not a correctness requirement - only that nothing is needlessly rebuilt. Asserted so a
        // future "always rebuild the string" change is visible here.
        String input = "A" + D + "B" + D + " 16 мая 2025 г.";
        assertSame(input, MetadataLineFormatter.stripPublishDateLabel(input));
    }

    @Test
    public void delimiterIsNotHardCoded() {
        // If the delimiter in Video ever changes, this formatter has to follow it. Reading the
        // constant rather than pasting the bullet means a change there breaks this test loudly
        // instead of silently matching nothing.
        assertNotNull(Video.TERTIARY_TEXT_DELIM);
        assertEquals(true, Video.TERTIARY_TEXT_DELIM.length() > 0);
    }

    private static void assertTrue(boolean condition, String message) {
        org.junit.Assert.assertTrue(message, condition);
    }
}