package com.liskovsoft.smartyoutubetv2.common.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * GRTubeYou: the comments button joining the player's button row.
 *
 * <p>Plain JUnit, no Robolectric: the migration is a pure function precisely so it can run here,
 * since {@code PlayerTweaksData} itself needs an {@code AppPrefs}. The masks it compares against
 * are package-private for the same reason {@code migrateStatsToQuality} is - they were private
 * until there was a test that could fail if they were wrong.
 *
 * <p>The change looks like one line and is not. {@code mPlayerButtons} is persisted, so adding
 * {@code PLAYER_BUTTON_CHAT} to {@link PlayerTweaksData#PLAYER_BUTTON_DEFAULT} on its own would
 * light the button up on fresh installs and nowhere else. Everyone already on the beta keeps the
 * set they were given, and the changelog describes something that did not happen to them. This
 * migration is the half of the change that makes it reach people.
 *
 * <p>The second half is what it must NOT do. This runs on every launch against the viewer's own
 * button choice, and a viewer who deliberately switched something off must not have it switched
 * back by a release note. Hence exact-mask equality rather than "contains everything we want":
 * the looser test would match a viewer who turned comments OFF and put the button straight back.
 */
public class PlayerButtonsDefaultSetMigrationTest {
    private static int migrate(int stored) {
        return PlayerTweaksData.migrateStoredDefaultSets(stored);
    }

    // ---- what the change is for ------------------------------------------------

    /** The one this release is about: the nine-button set gains comments. */
    @Test
    public void trimmedNineWithoutComments_becomesTheSetWithComments() {
        int result = migrate(PlayerTweaksData.PLAYER_BUTTON_DEFAULT_GRTUBEYOU_V2);

        assertEquals(PlayerTweaksData.PLAYER_BUTTON_DEFAULT, result);
        assertTrue("the comments flag has to actually be on afterwards - asserting equality with "
                        + "the default would pass just as well if both were wrong",
                (result & PlayerTweaksData.PLAYER_BUTTON_CHAT) != 0);
    }

    /** The comments button is what moved, so prove the old set did NOT already have it. */
    @Test
    public void theSetWeMigrateFrom_reallyLacksComments() {
        assertEquals("if V2 already contained the chat flag this whole migration would be a no-op "
                        + "and the test above would be proving nothing",
                0, PlayerTweaksData.PLAYER_BUTTON_DEFAULT_GRTUBEYOU_V2
                        & PlayerTweaksData.PLAYER_BUTTON_CHAT);
    }

    /** Both earlier defaults move forward too, so nobody is stranded on an old row. */
    @Test
    public void everyRetiredDefault_reachesTheCurrentOne() {
        assertEquals(PlayerTweaksData.PLAYER_BUTTON_DEFAULT,
                migrate(PlayerTweaksData.PLAYER_BUTTON_DEFAULT_GRTUBEYOU_V1));
        assertEquals(PlayerTweaksData.PLAYER_BUTTON_DEFAULT,
                migrate(PlayerTweaksData.PLAYER_BUTTON_DEFAULT_LEGACY));
    }

    // ---- what the change must NOT do --------------------------------------------

    @Test
    public void currentDefault_passesThroughByteForByte() {
        assertEquals(PlayerTweaksData.PLAYER_BUTTON_DEFAULT,
                migrate(PlayerTweaksData.PLAYER_BUTTON_DEFAULT));
    }

    /**
     * The safety test, and the one that has to exist.
     *
     * <p>This is a strict SUPERSET of the old default - the viewer turned subtitles on and left
     * everything else alone - so it is the only shape that tells exact-equality apart from the
     * looser "contains everything we want" test.
     *
     * <p>Written that way after the looser version was actually tried: the migration was changed
     * to {@code (stored & V2) == V2} and all seven tests still passed. The set this file used to
     * check lacked a flag V2 needs, so both implementations left it alone and the test proved
     * nothing. Under the loose version this set gets rewritten to the default, which silently
     * switches the viewer's subtitles back off - the exact thing the equality test exists to
     * prevent, and the exact thing a changelog must never do to someone's settings.
     */
    @Test
    public void aViewerWhoTurnedSubtitlesOn_keepsThem() {
        int stored = PlayerTweaksData.PLAYER_BUTTON_DEFAULT_GRTUBEYOU_V2
                | PlayerTweaksData.PLAYER_BUTTON_SUBTITLES;

        assertNotEquals("this set has to be a strict superset of the old default, or it cannot "
                        + "tell exact equality apart from a 'contains everything' test",
                PlayerTweaksData.PLAYER_BUTTON_DEFAULT_GRTUBEYOU_V2, stored);
        assertEquals(stored, migrate(stored));
    }

    /** A set the viewer trimmed: the gears, and everything that is not the row they keep. */
    @Test
    public void aViewerWhoTrimmedTheRow_keepsTheirRow() {
        int stored = PlayerTweaksData.PLAYER_BUTTON_LIKE
                | PlayerTweaksData.PLAYER_BUTTON_DISLIKE
                | PlayerTweaksData.PLAYER_BUTTON_PLAYER_SETTINGS;

        assertEquals(stored, migrate(stored));
    }

    @Test
    public void zero_passesThrough() {
        assertEquals(0, migrate(0));
    }
}
