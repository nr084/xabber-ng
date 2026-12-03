/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.utils;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.content.ContextCompat;
import com.xabber.android.data.connection.ConnectionSettings;
import com.xabber.android.data.connection.ProxyType;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;

/** Avoid a failed first login while Android 17 is waiting for local network permission. */
public final class LocalNetworkAccess {
    public static final String PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK";
    private LocalNetworkAccess() { }

    public static boolean canConnect(Context context, ConnectionSettings settings) {
        return Build.VERSION.SDK_INT < 37
                || ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED
                || !usesKnownLocalEndpoint(settings);
    }

    public static boolean usesKnownLocalEndpoint(ConnectionSettings settings) {
        // The socket connects to the proxy, so a remote proxy does not require LAN access
        // merely because the destination server has a private address. Same-profile
        // loopback (for example Orbot) is separate from the LAN permission.
        if (settings.getProxyType() == ProxyType.orbot) return false;
        if (settings.getProxyType() == ProxyType.http || settings.getProxyType() == ProxyType.socks4
                || settings.getProxyType() == ProxyType.socks5) return isLocalHost(settings.getProxyHost());
        return isLocalHost(settings.isCustomHostAndPort()
                ? settings.getHost() : settings.getServerName().toString());
    }

    /** Pure classification of explicit names and numeric addresses; never resolves DNS here. */
    public static boolean isLocalHost(String value) {
        if (value == null || value.trim().isEmpty()) return false;
        String host = value.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        int zone = host.indexOf('%');
        if (zone >= 0) host = host.substring(0, zone);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if ("localhost".equals(host) || host.endsWith(".localhost")) return false;
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true;
        boolean numeric = host.matches("[0-9]+(?:\\.[0-9]+){3}")
                || (host.indexOf(':') >= 0 && host.matches("[0-9a-f:.]+"));
        if (numeric) {
            try {
                InetAddress address = InetAddress.getByName(host);
                if (address.isLoopbackAddress()) return false;
                byte[] bytes = address.getAddress();
                boolean uniqueLocalIpv6 = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
                return uniqueLocalIpv6 || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                        || address.isMulticastAddress();
            } catch (UnknownHostException invalidAddress) { return false; }
        }
        return host.indexOf('.') < 0 && host.indexOf(':') < 0;
    }
}
