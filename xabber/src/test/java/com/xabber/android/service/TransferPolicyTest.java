/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.service;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class TransferPolicyTest {
    @Test public void signedHttpsUrlKeepsItsOpaqueQuery() throws Exception {
        assertEquals("https://files.example.org/a.jpg?token=a%2Fb&expires=42",
                TransferPolicy.secureUrl("https://files.example.org/a.jpg?token=a%2Fb&expires=42").toString());
    }

    @Test public void cleartextCredentialsAndFragmentsAreRejected() {
        for (String url : new String[]{null, "file:///data/data/accounts", "http://files.example.org/a",
                "https://user:secret@files.example.org/a", "https://files.example.org/a#token", "invalid"}) {
            try { TransferPolicy.secureUrl(url); fail("Accepted unsafe URL"); }
            catch (IOException expected) { }
        }
    }

    @Test public void standardUploadCredentialsAreAccepted() throws Exception {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer opaque-token");
        headers.put("Cookie", "upload=opaque");
        headers.put("Expires", "Wed, 21 Oct 2037 07:28:00 GMT");
        TransferPolicy.validateUploadHeaders(headers);
    }

    @Test public void headerInjectionAndAuthorityOverridesAreRejected() {
        assertInvalidHeader("Host", "attacker.example");
        assertInvalidHeader("Content-Length", "0");
        assertInvalidHeader("Authorization", "Bearer a\r\nHost: attacker.example");
        assertInvalidHeader("Cookie", "a=\u0000");
        assertInvalidHeader("Expires", null);
    }

    @Test public void caseInsensitiveDuplicateCredentialsAreRejected() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer first");
        headers.put("authorization", "Bearer second");
        try { TransferPolicy.validateUploadHeaders(headers); fail("Accepted conflicting credentials"); }
        catch (IOException expected) { }
    }

    private static void assertInvalidHeader(String name, String value) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(name, value);
        try { TransferPolicy.validateUploadHeaders(headers); fail("Accepted unsafe header"); }
        catch (IOException expected) { }
    }
}
