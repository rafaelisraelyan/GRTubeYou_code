package com.liskovsoft.smartyoutubetv2.common.proxy;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * http_proxy=http://USERNAME:PASSWORD@PROXYIP:PROXYPORT
 */
public class PasswdURI {
    private final URI mURI;

    public PasswdURI(String uriString) throws URISyntaxException {
        mURI = new URI(uriString);
    }

    public String getScheme() {
        return mURI.getScheme();
    }

    public String getHost() {
        return mURI.getHost();
    }

    public int getPort() {
        return mURI.getPort();
    }

    static String credentials(String user, String password) {
        if (user == null || password == null) return "";
        return encode(user) + ":" + encode(password) + "@";
    }

    private static String encode(String text) {
        try {
            return java.net.URLEncoder.encode(text, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private String credential(int index) {
        String raw = mURI.getRawUserInfo();
        if (raw == null) return null;
        String[] parts = raw.split(":", 2);
        if (parts.length != 2) return null;
        try {
            // Existing settings may contain a literal plus.
            return java.net.URLDecoder.decode(parts[index].replace("+", "%2B"), "UTF-8");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public String getUsername() {
        return credential(0);
    }

    public String getPassword() {
        return credential(1);
    }
}
