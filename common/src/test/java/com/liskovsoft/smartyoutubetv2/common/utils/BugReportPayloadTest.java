package com.liskovsoft.smartyoutubetv2.common.utils;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Tests the user-visible report payload and JSON encoding without sending a report. */
public class BugReportPayloadTest {
    @Test
    public void defaultReportContainsNoSystemLogOrDeviceDetails() {
        BugReport report = BugReport.collect(null, "  ошибка  ");
        assertEquals("ошибка", report.getDescription());
        assertEquals("GRTubeYou", report.getHead());
        assertEquals("version: ?", report.getLog());
        assertEquals(1, report.getTotalLines());
        assertFalse(report.isTruncated());
    }

    @Test
    public void nullDescriptionIsEmpty() {
        assertEquals("", BugReport.collect(null, null, false).getDescription());
    }

    private static String quote(String value) throws Exception {
        Method method = BugReportSender.class.getDeclaredMethod("quote", String.class);
        method.setAccessible(true);
        return (String) method.invoke(null, value);
    }

    @Test
    public void plainTextIsUnchangedInsideQuotes() throws Exception {
        assertEquals("\"hello world\"", quote("hello world"));
    }

    @Test
    public void quotesInTheLogAreEscaped() throws Exception {
        // A single stray quote turns the whole body into invalid JSON, and the receiver answers
        // 400 - so the report is lost, not mangled.
        assertEquals("\"he said \\\"hi\\\"\"", quote("he said \"hi\""));
    }

    @Test
    public void backslashesAreEscaped() throws Exception {
        // File paths in a log are the common case, and \d or \n in a path is not rare.
        assertEquals("\"C:\\\\dir\\\\file\"", quote("C:\\dir\\file"));
    }

    @Test
    public void newlinesAndTabsBecomeEscapesNotLiteralBytes() throws Exception {
        String quoted = quote("line1\nline2\tend");

        assertEquals("\"line1\\nline2\\tend\"", quoted);
        assertFalse("a literal newline inside a JSON string is invalid JSON",
                quoted.contains("\n"));
        assertFalse("a literal tab inside a JSON string is invalid JSON",
                quoted.contains("\t"));
    }

    @Test
    public void carriageReturnIsEscapedToo() throws Exception {
        // Log lines end \r\n on some devices. \r alone is a control character JSON forbids
        // unescaped, so this is not a theoretical case.
        assertEquals("\"a\\r\\nb\"", quote("a\r\nb"));
    }

    @Test
    public void controlCharactersBecomeUnicodeEscapes() throws Exception {
        // BEL, backspace and the like come straight out of a stack trace. They are below 0x20,
        // which is exactly where JSON stops allowing raw bytes.
        String quoted = quote("bell\u0007back\b");

        assertTrue("expected \\u escapes, got: " + quoted, quoted.contains("\\u0007"));
        assertTrue("expected \\u escapes, got: " + quoted, quoted.contains("\\b"));
    }

    @Test
    public void nullBecomesJsonNull() throws Exception {
        // Not an empty string: an empty string is a value, and the receiver treats an empty
        // description as "the user wrote nothing", which is the intent.
        assertEquals("null", quote(null));
    }

    @Test
    public void cyrillicSurvivesAsIs() throws Exception {
        // The log and the description are Russian in practice. JSON is UTF-8 and carries these
        // literally; escaping them would be legal but unreadable in the receiver.
        assertEquals("\"ошибка воспроизведения\"", quote("ошибка воспроизведения"));
    }

    @Test
    public void theReceiverIsConfigured() {
        // This is the guard that 32.67 beta1 shipped without: the endpoint was still an empty
        // string, so the tile reported the feature as not set up and every report was refused
        // before it left the device. A test that reads the real constant makes that state
        // visible at build time instead of after a user reports a dead button.
        assertTrue("BugReportSender.ENDPOINT is empty - the receiver was never filled in",
                BugReportSender.isConfigured());
    }

    @Test
    public void theEndpointIsAPlainUrlCarryingNoCredential() throws Exception {
        String endpoint = readEndpoint();

        assertTrue("must be https, got: " + endpoint, endpoint.startsWith("https://"));

        // No token, no chat id, no key: the app must carry an address and nothing else. A token
        // here would be a token handed to everyone who downloads the APK.
        assertFalse("the app must not carry the bot token",
                endpoint.matches(".*\\d{8,}:[A-Za-z0-9_-]{30,}.*"));
    }

    @Test
    public void theSecretPathIsLongEnoughNotToBeGuessed() throws Exception {
        String endpoint = readEndpoint();
        String path = endpoint.substring(endpoint.lastIndexOf('/') + 1);

        // 30 characters off a 29-symbol alphabet with no ambiguous symbols. Below about 20 the
        // path is worth a sweep, and a sweep here means spam in the developer's chat.
        assertTrue("secret path is only " + path.length() + " characters: " + path,
                path.length() >= 24);
    }

    private static String readEndpoint() throws Exception {
        java.lang.reflect.Field field = BugReportSender.class.getDeclaredField("ENDPOINT");
        field.setAccessible(true);
        return (String) field.get(null);
    }

    // ------------------------------------------------------------------ status handling

    private static String explain(int status) throws Exception {
        Method method = BugReportSender.class.getDeclaredMethod("explain", int.class, String.class);
        method.setAccessible(true);
        return (String) method.invoke(null, status, "");
    }

    @Test
    public void rateLimitIsExplainedAsSuchRatherThanAsAServerError() throws Exception {
        // "try later" is actionable; "server said 429" is not, and on a TV it is the difference
        // between the user waiting and the user reporting the app as broken.
        assertEquals("too many reports, try later", explain(429));
    }

    @Test
    public void anEmptyReportIsToldApartFromAServerFault() throws Exception {
        assertEquals("the report was rejected as empty", explain(400));
        assertEquals("the receiver could not forward it", explain(502));
    }

    @Test
    public void aStalePathIsNamedAsSuch() throws Exception {
        // 404 after a redeploy means the app carries a path the worker no longer has. Saying
        // "server said 404" hides that the build is the thing that needs rebuilding.
        assertEquals("the receiver address is stale", explain(404));
    }

    @Test
    public void anUnknownStatusStillCarriesTheNumber() throws Exception {
        // Never an empty message: an unexplained failure leaves the user with nothing to
        // report back to us.
        String reason = explain(418);
        assertNotNull(reason);
        assertTrue("expected the status in the text, got: " + reason, reason.contains("418"));
        assertFalse("reason must not be blank", reason.trim().isEmpty());
    }
}