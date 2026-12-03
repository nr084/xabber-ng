/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class LocalNetworkAccessTest {
    @Test public void explicitLanAddressesRequirePermission() {
        for (String host : new String[]{"10.1.2.3", "172.16.0.1", "172.31.255.254", "192.168.10.5",
                "169.254.1.5", "fc00::1", "fd12:3456::1", "[fe80::1234%wlan0]"}) {
            assertTrue(host, LocalNetworkAccess.isLocalHost(host));
        }
    }

    @Test public void explicitLocalNamesRequirePermission() {
        for (String host : new String[]{"xmpp.local", "XMPP.LAN.", "chat.home.arpa", "home-server"}) {
            assertTrue(host, LocalNetworkAccess.isLocalHost(host));
        }
    }

    @Test public void publicHostsAreNotBlockedByOptionalLanPermission() {
        for (String host : new String[]{"xmpp.example.org", "8.8.8.8", "172.15.0.1", "172.32.0.1",
                "2001:4860:4860::8888"}) assertFalse(host, LocalNetworkAccess.isLocalHost(host));
    }

    @Test public void sameProfileLoopbackDoesNotRequireLanPermission() {
        for (String host : new String[]{"localhost", "test.localhost", "127.0.0.1", "[::1]"}) {
            assertFalse(host, LocalNetworkAccess.isLocalHost(host));
        }
    }
}
