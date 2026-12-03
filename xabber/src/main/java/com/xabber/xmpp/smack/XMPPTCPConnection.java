package com.xabber.xmpp.smack;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.tcp.XMPPTCPConnectionConfiguration;
import java.io.IOException;

/**
 * Compatibility boundary for Xabber's account layer.
 *
 * All TCP, TLS, authentication and stream-management state is owned by maintained
 * Smack. Do not copy Smack internals into this class. The old fork's pre-bind
 * proprietary token request is deliberately not inserted into the TLS/SASL flow.
 */
public final class XMPPTCPConnection extends org.jivesoftware.smack.tcp.XMPPTCPConnection {
    private final boolean unsupportedLegacyTls;

    public XMPPTCPConnection(XMPPTCPConnectionConfiguration configuration,
                            boolean unsupportedLegacyTls) {
        super(configuration);
        this.unsupportedLegacyTls = unsupportedLegacyTls;
    }

    @Override
    protected void connectInternal()
            throws SmackException, IOException, XMPPException, InterruptedException {
        if (unsupportedLegacyTls) {
            throw new IOException("Direct TLS from legacy Xabber is not supported by this build. "
                    + "Select required STARTTLS and the server's STARTTLS port (normally 5222).");
        }
        super.connectInternal();
    }
}
