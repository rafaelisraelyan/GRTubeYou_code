package com.liskovsoft.smartyoutubetv2.common.utils;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * GRTubeYou: tidying the metadata line shown under the video title.
 *
 * <p>The line comes from YouTube's own localized metadata and reads, in Russian,
 * "Канал • 537 тыс. просмотров • Дата публикации: 16 мая 2025 г." The overlay wants
 * "Канал • 537 тыс. просмотров • 16 мая 2025 г." - the label is longer than the date it
 * introduces, and it is a UI label rather than information about the video.
 *
 * <p>It lives here, in {@code common}, rather than in the playback fragment for one reason: it
 * is pure string handling, and this is where the tests are. As a private method of a fragment it
 * could only be reached by loading the whole Android view hierarchy, which is not something a
 * unit test can do on a machine with no device - so it would have shipped untested, which is how
 * the earlier version of this line shipped with the subscriber count still in it.
 *
 * <p>Nothing is added or removed except the label. The channel name, the view count and the date
 * itself are all returned exactly as they arrived.
 */
public final class MetadataLineFormatter {
    /**
     * The shape of a label that introduces the publish date: optional whitespace that separates
     * it from the bullet before it, a short run of characters with no colon or bullet in it, then
     * a colon and a space.
     *
     * <p>Matched by shape and not by the Russian words, because the string is localized by
     * YouTube and not by this app. Stripping the literal "Дата публикации" would fix the Russian
     * build and quietly leave every other language with the label still there.
     *
     * <p>Group 1 is the leading whitespace, and it is put back on the way out. Without that the
     * label came off together with the space that separated it from the bullet and the line read
     * "537 тыс. просмотров •16 мая" - which is why the test asserts the space and not only the
     * words.
     *
     * <p>Both boundaries are load-bearing. The cap of 40 characters keeps a long sentence that
     * happens to contain a colon from being read as a label. The mandatory whitespace after the
     * colon keeps a bare clock time out: "16:05" has none, and dropping its "16" would be losing
     * data over a cosmetic rule.
     */
    private static final Pattern DATE_LABEL_PREFIX = Pattern.compile("^(\\s*)([^:\u2022]{2,40}):\\s+");

    private MetadataLineFormatter() {
    }

    /**
     * Removes a leading "something: " label from the last segment of the metadata line.
     *
     * <p>Only the last segment is touched, so the channel name and the view count can never be
     * affected. A string with no delimiter in it is returned unchanged.
     *
     * @param subtitle the raw metadata line, may be null
     * @return the line without its date label, or the argument itself when there was nothing to
     *         strip or the argument was null
     */
    public static CharSequence stripPublishDateLabel(CharSequence subtitle) {
        if (subtitle == null) {
            return null;
        }

        String text = subtitle.toString();
        int delimLength = Video.TERTIARY_TEXT_DELIM.length();
        int delim = text.lastIndexOf(Video.TERTIARY_TEXT_DELIM);

        if (delim < 0) {
            return subtitle;
        }

        String lastSegment = text.substring(delim + delimLength);
        Matcher label = DATE_LABEL_PREFIX.matcher(lastSegment);

        if (!label.lookingAt()) {
            return subtitle;
        }

        // The bullet's own trailing space goes back in, so the parts stay separated instead of
        // arriving glued together as "просмотров •16 мая".
        String separator = label.group(1);

        return text.substring(0, delim + delimLength) + separator + lastSegment.substring(label.end());
    }
}