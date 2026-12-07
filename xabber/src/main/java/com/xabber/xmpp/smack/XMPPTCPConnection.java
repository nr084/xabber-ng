package com.xabber.xmpp.smack;

import com.xabber.android.data.connection.DirectTlsSocketFactory;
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
    private final DirectTlsSocketFactory directTls;
    private final boolean unsupportedProxy;

    public XMPPTCPConnection(XMPPTCPConnectionConfiguration configuration,
                            DirectTlsSocketFactory directTls, boolean unsupportedProxy) {
        super(configuration);
        this.directTls = directTls;
        this.unsupportedProxy = unsupportedProxy;
    }

    @Override
    protected void connectInternal()
            throws SmackException, IOException, XMPPException, InterruptedException {
        if (unsupportedProxy) throw new IOException("Select STARTTLS when using a proxy");
        super.connectInternal();
        if (directTls != null && !directTls.isVerified()) {
            instantShutdown();
            throw new IOException("Direct TLS is not verified");
        }
    }

    @Override public boolean isSecureConnection() {
        return directTls == null ? super.isSecureConnection() : directTls.isVerified();
    }
}
