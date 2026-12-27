package com.liskovsoft.smartyoutubetv2.common.misc;

import com.liskovsoft.mediaserviceinterfaces.data.PlaylistInfo;
import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class WatchLaterTest {
    private PlaylistInfo playlist(String id) {
        return new PlaylistInfo() {
            public String getTitle() { return "Watch Later"; }
            public String getPlaylistId() { return id; }
            public boolean isSelected() { return false; }
            public int getSize() { return 0; }
            public int getCurrentIndex() { return 0; }
        };
    }

    @Test public void findsByIdRegardlessOfOrderOrTitle() {
        PlaylistInfo target = playlist("WL");
        assertSame(target, MediaServiceManager.findWatchLater(Arrays.asList(playlist("PL1"), null, target)));
    }

    @Test public void neverFallsBackToPersonalPlaylist() {
        assertNull(MediaServiceManager.findWatchLater(Collections.emptyList()));
        assertNull(MediaServiceManager.findWatchLater(Collections.singletonList(playlist("PL1"))));
    }
}
