package com.liskovsoft.smartyoutubetv2.common.proxy;

import org.junit.Test;
import static org.junit.Assert.*;

public class PasswdURITest {
    @Test public void specialCharactersRoundTrip() throws Exception {
        String user = "a:b@domain";
        String password = "тест /@:+%#?";
        PasswdURI value = new PasswdURI("http://" + PasswdURI.credentials(user, password) + "example.org:8080");
        assertEquals(user, value.getUsername());
        assertEquals(password, value.getPassword());
        assertEquals("example.org", value.getHost());
    }

    @Test public void legacySettingsKeepPlusAndColon() throws Exception {
        PasswdURI value = new PasswdURI("socks://a+b:c+d:e@example.org:1080");
        assertEquals("a+b", value.getUsername());
        assertEquals("c+d:e", value.getPassword());
        assertNull(new PasswdURI("http://example.org:80").getPassword());
    }
}
