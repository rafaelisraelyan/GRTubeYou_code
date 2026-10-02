package com.liskovsoft.smartyoutubetv2.common.prefs;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * GRTubeYou: the stats-for-quality swap in the player's button row.
 *
 * <p>Plain JUnit, no Robolectric: the migration is a pure bit function precisely so it
 * can run here (PlayerTweaksData itself needs an AppPrefs).
 *
 * <p>Two halves, as usual. The first is what the change is for: a stored set holding
 * stats but not quality comes back with quality instead of stats. The second is what
 * it must NOT do, and it matters more - this runs on every launch against the viewer's
 * own button choice:
 *
 * <ul>
 *   <li>a fresh install (the current default) passes through byte for byte;
 *   <li>a set holding BOTH buttons is left alone - the viewer asked for both;
 *   <li>a set holding NEITHER is left alone - nothing to swap;
 *   <li>a lone quality flag is never cleared - the migration only ever ADDS quality.
 * </ul>
 */
public class PlayerButtonsMigrationTest {
    private static int migrate(int stored) {
        return PlayerTweaksData.migrateStatsToQuality(stored);
    }

    // ---- what the change is for ------------------------------------------------

    @Test
    public void statsWithoutQuality_becomesQualityWithoutStats() {
        int stored = PlayerTweaksData.PLAYER_BUTTON_PLAY_PAUSE
                | PlayerTweaksData.PLAYER_BUTTON_VIDEO_STATS;

        int result = migrate(stored);

        assertTrue((result & PlayerTweaksData.PLAYER_BUTTON_HIGH_QUALITY) != 0);
        assertTrue((result & PlayerTweaksData.PLAYER_BUTTON_VIDEO_STATS) == 0);
        // everything else survives the swap
        assertTrue((result & PlayerTweaksData.PLAYER_BUTTON_PLAY_PAUSE) != 0);
    }

    @Test
    public void statsBitIsCleared_notJustMasked() {
        int result = migrate(PlayerTweaksData.PLAYER_BUTTON_VIDEO_STATS);

        assertEquals(PlayerTweaksData.PLAYER_BUTTON_HIGH_QUALITY, result);
    }

    // ---- what the change must NOT do --------------------------------------------

    @Test
    public void currentDefault_passesThroughUntouched() {
        assertEquals(PlayerTweaksData.PLAYER_BUTTON_DEFAULT,
                migrate(PlayerTweaksData.PLAYER_BUTTON_DEFAULT));
    }

    @Test
    public void bothButtonsSet_leftAlone() {
        int stored = PlayerTweaksData.PLAYER_BUTTON_VIDEO_STATS
                | PlayerTweaksData.PLAYER_BUTTON_HIGH_QUALITY
                | PlayerTweaksData.PLAYER_BUTTON_LIKE;

        assertEquals(stored, migrate(stored));
    }

    @Test
    public void neitherButtonSet_leftAlone() {
        int stored = PlayerTweaksData.PLAYER_BUTTON_LIKE
                | PlayerTweaksData.PLAYER_BUTTON_DISLIKE;

        assertEquals(stored, migrate(stored));
    }

    @Test
    public void qualityAlone_isNeverCleared() {
        int stored = PlayerTweaksData.PLAYER_BUTTON_HIGH_QUALITY;

        assertEquals(stored, migrate(stored));
    }

    @Test
    public void zero_passesThrough() {
        assertEquals(0, migrate(0));
    }
}
