package com.xabber.android.data.connection;

import org.jivesoftware.smack.util.dns.minidns.MiniDnsResolver;

/** Maintained DNS/SRV resolver; replaces the abandoned dnsjava fork. */
public final class ExtDNSJavaResolver {
    private ExtDNSJavaResolver() { }

    public static void setup() {
        MiniDnsResolver.setup();
    }
}
