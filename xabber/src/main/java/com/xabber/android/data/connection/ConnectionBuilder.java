package com.xabber.android.data.connection;

import android.util.Patterns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.log.LogManager;
import com.xabber.xmpp.smack.SASLXTOKENMechanism;
import com.xabber.xmpp.smack.XMPPTCPConnection;
import org.jivesoftware.smack.tcp.XMPPTCPConnectionConfiguration;
import org.jivesoftware.smack.ConnectionConfiguration;

import org.jivesoftware.smack.SASLAuthentication;
import org.jivesoftware.smack.proxy.ProxyInfo;
import org.jivesoftware.smack.sasl.core.SASLXOauth2Mechanism;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.NoSuchAlgorithmException;

import javax.net.ssl.SSLContext;


class ConnectionBuilder {
    private static final String LOG_TAG = ConnectionBuilder.class.getSimpleName();

    public static @NonNull XMPPTCPConnection build(AccountJid account, @NonNull final ConnectionSettings connectionSettings) {
        XMPPTCPConnectionConfiguration.Builder builder = XMPPTCPConnectionConfiguration.builder();

        builder.setXmppDomain(connectionSettings.getServerName());
        boolean direct = connectionSettings.getTlsMode() == TLSMode.direct;

        if (connectionSettings.isCustomHostAndPort()) {
            setCustomHost(connectionSettings, builder);

            builder.setPort(connectionSettings.getPort());
        } else {
            InetAddress literal = getIpAddressOrNull(connectionSettings.getServerName().toString());
            if (literal != null) {
                builder.setHostAddress(literal);
                builder.setPort(direct ? 5223 : 5222);
            } else if (direct) {
                builder.setHost(connectionSettings.getServerName().toString());
                builder.setPort(5223);
            }
        }

        // Raw stanza debugging exposes message bodies and authentication material.
        builder.setDebuggerFactory(null);
        // The socket factory enforces TLS itself in Direct TLS mode.
        builder.setSecurityMode(direct ? ConnectionConfiguration.SecurityMode.disabled
                : ConnectionConfiguration.SecurityMode.required);
        // Compression mixes secrets and user-controlled data; keep it disabled.
        builder.setCompressionEnabled(false);
        builder.setSendPresence(false);
        builder.setUsernameAndPassword(connectionSettings.getUserName(), connectionSettings.getPassword());
        builder.setResource(connectionSettings.getResource());

        ProxyInfo proxy = getProxyInfo(connectionSettings);
        if (!direct) builder.setProxyInfo(proxy);

        // Use the platform certificate-chain trust and verify the XMPP service
        // identity, never the unauthenticated SRV target or an arbitrary host.
        ServerCertificateTrust trust = new ServerCertificateTrust(account, connectionSettings);
        builder.setCustomX509TrustManager(trust);
        builder.setHostnameVerifier(trust);
        String[] protocols = supportedTlsProtocols();
        DirectTlsSocketFactory directTls = direct
                ? new DirectTlsSocketFactory(connectionSettings.getServerName().toString(), protocols, trust) : null;
        if (directTls != null) {
            builder.setSocketFactory(directTls);
        }
        builder.setEnabledSSLProtocols(protocols);
        builder.setConnectTimeout(20_000);

        // if account have token
        if (connectionSettings.getToken() != null && !connectionSettings.getToken().isEmpty()
                && connectionSettings.getPassword() != null
                && connectionSettings.getPassword().isEmpty()) {
            // then enable only SASLXOauth2Mechanism
            builder.addEnabledSaslMechanism(SASLXOauth2Mechanism.NAME);

            // and set token as password
            builder.setUsernameAndPassword(connectionSettings.getUserName(), connectionSettings.getToken());
        }

        // X-TOKEN
        if (connectionSettings.getXToken() != null && !connectionSettings.getXToken().isExpired()) {
            LogManager.d(LOG_TAG, "Authorization with x-token");
            SASLAuthentication.registerSASLMechanism(new SASLXTOKENMechanism());
            builder.addEnabledSaslMechanism(SASLXTOKENMechanism.NAME);
            builder.setUsernameAndPassword(connectionSettings.getUserName(), connectionSettings.getXToken().getToken());
        }

        LogManager.i(LOG_TAG, "new XMPPTCPConnection " + connectionSettings.getServerName());
        return new XMPPTCPConnection(builder.build(), directTls, direct && proxy != null);
    }

    private static String[] supportedTlsProtocols() {
        try {
            java.util.List<String> supported = java.util.Arrays.asList(
                    SSLContext.getDefault().getSupportedSSLParameters().getProtocols());
            java.util.List<String> enabled = new java.util.ArrayList<>();
            if (supported.contains("TLSv1.3")) enabled.add("TLSv1.3");
            if (supported.contains("TLSv1.2")) enabled.add("TLSv1.2");
            if (enabled.isEmpty()) throw new IllegalStateException("TLS 1.2 or newer is required");
            return enabled.toArray(new String[0]);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Platform TLS is unavailable", e);
        }
    }

    private static void setCustomHost(@NonNull ConnectionSettings connectionSettings, XMPPTCPConnectionConfiguration.Builder builder) {
        String host = connectionSettings.getHost();
        InetAddress ipAddressOrNull = getIpAddressOrNull(host);

        LogManager.i(LOG_TAG, "setCustomHost. host: " + host + " ip address: " + ipAddressOrNull);

        if (ipAddressOrNull != null) {
            LogManager.i(LOG_TAG, "Using custom IP address " + ipAddressOrNull);
            builder.setHostAddress(ipAddressOrNull);
        } else {
            LogManager.i(LOG_TAG, "Using custom host " + host);
            builder.setHost(host);
        }
    }

    @Nullable
    private static InetAddress getIpAddressOrNull(String host) {
        InetAddress ipAddress = null;

        if (Patterns.IP_ADDRESS.matcher(host).matches()) {
            try {
                ipAddress = InetAddress.getByName(host);
            } catch (UnknownHostException e) {
                LogManager.exception(LOG_TAG, e);
            }
        }

        return ipAddress;
    }

    private static ProxyInfo getProxyInfo(ConnectionSettings connectionSettings) {

        ProxyInfo proxyInfo = null;

        ProxyType proxyType = connectionSettings.getProxyType();

        String proxyHost = connectionSettings.getProxyHost();
        int proxyPort = connectionSettings.getProxyPort();
        String proxyPassword = connectionSettings.getProxyPassword();
        String proxyUser = connectionSettings.getProxyUser();

        if (proxyType != null) {
            switch (proxyType) {
                case http:
                    proxyInfo = ProxyInfo.forHttpProxy(proxyHost, proxyPort, proxyUser, proxyPassword);
                    break;

                case socks4:
                    proxyInfo = ProxyInfo.forSocks4Proxy(proxyHost, proxyPort, proxyUser, proxyPassword);
                    break;

                case socks5:
                    proxyInfo = ProxyInfo.forSocks5Proxy(proxyHost, proxyPort, proxyUser, proxyPassword);
                    break;

                case orbot:
                    proxyHost = "localhost";
                    proxyPort = 9050;
                    proxyPassword = "";
                    proxyUser = "";
                    proxyInfo = ProxyInfo.forSocks5Proxy(proxyHost, proxyPort, proxyUser, proxyPassword);
                    break;

                case none:
                default:
                    proxyInfo = null;
            }
        }

        return proxyInfo;
    }
}
