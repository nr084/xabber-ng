package com.xabber.android.data.connection;

import org.junit.Test;
import static org.junit.Assert.*;

public class CustomDomainVerifierTest {
    @Test public void exactDnsAndIdnaNamesMatch() {
        assertTrue(CustomDomainVerifier.matchesDnsName("EXAMPLE.org", "example.org"));
        assertTrue(CustomDomainVerifier.matchesDnsName("пример.рф", "xn--e1afmkfd.xn--p1ai"));
        assertFalse(CustomDomainVerifier.matchesDnsName("example.org", "example.org.evil.test"));
    }
    @Test public void wildcardMatchesOnlyOneCompleteLabel() {
        assertTrue(CustomDomainVerifier.matchesDnsName("chat.example.org", "*.example.org"));
        assertFalse(CustomDomainVerifier.matchesDnsName("example.org", "*.example.org"));
        assertFalse(CustomDomainVerifier.matchesDnsName("a.chat.example.org", "*.example.org"));
        assertFalse(CustomDomainVerifier.matchesDnsName("example.org", "*.org"));
        assertFalse(CustomDomainVerifier.matchesDnsName("chat.example.org", "c*.example.org"));
        assertFalse(CustomDomainVerifier.matchesDnsName("127.0.0.1", "*.0.0.1"));
    }
    @Test public void malformedAndMissingNamesFailClosed() {
        assertFalse(CustomDomainVerifier.matchesDnsName(null, "example.org"));
        assertFalse(CustomDomainVerifier.matchesDnsName("example.org", ""));
        assertFalse(CustomDomainVerifier.matchesDnsName("example.org", "example.org" + ((char) 0) + ".evil.test"));
    }
}
