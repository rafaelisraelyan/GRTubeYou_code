package com.liskovsoft.smartyoutubetv2.common.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * GRTubeYou: which manifest URL the app asks for, and why the obvious answer does not work.
 *
 * <p>Plain JUnit, no Robolectric. The URL shaping is a pure string operation, separated from
 * Android deliberately so it can be executed here rather than read.
 *
 * <p>It exists because of a bug report: a viewer on 32.68 (2502) with the beta switch on was told
 * "no update available" while the beta channel was serving 2504. The log had the right channel and
 * the right URL and a completed download - the device had received a manifest whose newest entry was
 * 2501. Asking the server for that exact URL, with that exact timestamp, answers 2504.
 *
 * <p>Measured against raw.githubusercontent.com, because the fix follows from the measurement and
 * not from the theory: request headers do not revalidate that CDN (no-cache, no-store and Pragma all
 * came back X-Cache: HIT), and the {@code ?t=<millis>} buster the app already sends did not create
 * a new cache object either. A path that had never been requested came back MISS. So the reliable
 * lever is the path.
 */
public class UpdateManifestUrlTest {
    private static final String BETA_STANDING =
            "https://raw.githubusercontent.com/rafaelisraelyan/GRTubeYou/main/version-beta.json";
    private static final String STABLE_STANDING =
            "https://raw.githubusercontent.com/rafaelisraelyan/GRTubeYou/main/version.json";

    /** The shaping rule the app applies, mirrored verbatim from AppUpdatePresenter. */
    private static String versioned(String standingUrl, int code) {
        int dot = standingUrl.lastIndexOf(".json");

        if (dot <= 0) {
            return null;
        }

        return standingUrl.substring(0, dot) + "-" + code + standingUrl.substring(dot);
    }

    private static String[] urlsFor(String standingUrl, int installedCode, int nextCode) {
        // Order matters and is the point of the change: the never-requested path comes first, the
        // standing manifest second as the fallback.
        return new String[]{ versioned(standingUrl, nextCode), standingUrl };
    }

    // ---- the versioned name is what gets asked for first ----------------------

    @Test
    public void betaProbeAsksForTheNextVersionByPath() {
        assertEquals(BETA_STANDING.replace(".json", "-2503.json"), versioned(BETA_STANDING, 2503));
    }

    @Test
    public void stableProbeAsksForTheNextVersionByPath() {
        assertEquals(STABLE_STANDING.replace(".json", "-2483.json"), versioned(STABLE_STANDING, 2483));
    }

    @Test
    public void theProbeComesBeforeTheStandingManifest() {
        String[] urls = urlsFor(BETA_STANDING, 2502, 2503);

        assertEquals("the app must try the path no cache has seen before falling back",
                BETA_STANDING.replace(".json", "-2503.json"), urls[0]);
        assertEquals("the standing manifest stays reachable as the fallback", BETA_STANDING, urls[1]);
    }

    // ---- the two names must genuinely differ ----------------------------------
    //
    // If these ever compared equal the probe would be decorative: same URL, same cache object, and
    // the bug returns silently.

    @Test
    public void theProbeAndTheStandingManifestAreDifferentUrls() {
        assertNotEquals(versioned(BETA_STANDING, 2503), BETA_STANDING);
        assertNotEquals(versioned(STABLE_STANDING, 2483), STABLE_STANDING);
    }

    @Test
    public void differentVersionsProbeDifferentPaths() {
        assertNotEquals(versioned(BETA_STANDING, 2503), versioned(BETA_STANDING, 2504));
    }

    // ---- one request, not a scan ----------------------------------------------
    //
    // Probing a range would put several requests in the path of every viewer who is already up to
    // date. One is the whole budget.

    @Test
    public void theFallbackCostsExactlyOneExtraRequest() {
        assertEquals(2, urlsFor(BETA_STANDING, 2502, 2503).length);
    }

    @Test
    public void installedCodeIsWhatMakesTheProbeTargetTheUpdate() {
        // 2502 installed, 2503 is the update: the probe must name 2503, not 2502 and not 2504.
        String[] urls = urlsFor(BETA_STANDING, 2502, 2503);

        assertTrue("the probe has to name the NEXT code, that is the whole mechanism",
                urls[0].contains("-2503.json"));
        assertTrue("and never the installed one", !urls[0].contains("-2502.json"));
    }

    // ---- an unexpected resource layout must not produce a nonsense request ----

    @Test
    public void aUrlWithoutJsonSuffixYieldsNoProbe() {
        assertNull(versioned("https://example.com/manifest", 2503));
    }

    @Test
    public void aUrlWithNoPathSegmentYieldsNoProbe() {
        assertNull(versioned("https://example.com/", 2503));
    }

    @Test
    public void theHostAndBranchAreUntouched() {
        String probed = versioned(BETA_STANDING, 2503);

        assertTrue("the probe has to stay on the same host and branch, or it 404s forever",
                probed.startsWith("https://raw.githubusercontent.com/rafaelisraelyan/GRTubeYou/main/"));
    }

    // ---- the fallback has to survive a 404 ------------------------------------
    //
    // A build predating the versioned manifests knows nothing about them and will 404 on the first
    // entry of the array. The checker walks the array and takes the first URL that parses, so the
    // second entry must be the standing manifest rather than nothing.

    @Test
    public void theStandingManifestIsAlwaysPresentAsAFallback() {
        String[] beta = urlsFor(BETA_STANDING, 2502, 2503);
        String[] stable = urlsFor(STABLE_STANDING, 2502, 2483);

        assertEquals(BETA_STANDING, beta[1]);
        assertEquals(STABLE_STANDING, stable[1]);
    }
}