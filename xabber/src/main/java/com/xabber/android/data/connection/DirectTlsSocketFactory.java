package com.xabber.android.data.connection;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.security.GeneralSecurityException;
import javax.net.SocketFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;

/** Connects and verifies TLS before offering streams to the XMPP connection. */
public final class DirectTlsSocketFactory extends SocketFactory {
    private final String service;
    private final String[] protocols;
    private final ServerCertificateTrust trust;
    private final SSLSocketFactory tlsFactory;
    private volatile VerifiedSocket current;

    DirectTlsSocketFactory(String service, String[] protocols, ServerCertificateTrust trust) {
        this.service = service;
        this.protocols = protocols.clone();
        this.trust = trust;
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{trust}, null);
            tlsFactory = context.getSocketFactory();
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Platform TLS is unavailable", error);
        }
    }

    @Override public Socket createSocket() {
        return new VerifiedSocket();
    }

    @Override public Socket createSocket(String host, int port) throws IOException {
        return connect(new InetSocketAddress(host, port), null);
    }

    @Override public Socket createSocket(InetAddress host, int port) throws IOException {
        return connect(new InetSocketAddress(host, port), null);
    }

    @Override public Socket createSocket(String host, int port, InetAddress localAddress, int localPort) throws IOException {
        return connect(new InetSocketAddress(host, port), new InetSocketAddress(localAddress, localPort));
    }

    @Override public Socket createSocket(InetAddress host, int port, InetAddress localAddress, int localPort) throws IOException {
        return connect(new InetSocketAddress(host, port), new InetSocketAddress(localAddress, localPort));
    }

    private Socket connect(InetSocketAddress endpoint, InetSocketAddress local) throws IOException {
        var socket = new VerifiedSocket();
        if (local != null) socket.bind(local);
        socket.connect(endpoint);
        return socket;
    }

    public boolean isVerified() {
        var socket = current;
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    private final class VerifiedSocket extends Socket {
        private final Socket transport = new Socket();
        private volatile SSLSocket tls;

        @Override public void bind(SocketAddress address) throws IOException { transport.bind(address); }

        @Override public void connect(SocketAddress endpoint) throws IOException {
            connect(endpoint, 20_000);
        }

        @Override public void connect(SocketAddress endpoint, int timeout) throws IOException {
            boolean connected = false;
            try {
                transport.connect(endpoint, timeout);
                transport.setSoTimeout(35_000);
                var secured = (SSLSocket) tlsFactory.createSocket(transport, service, transport.getPort(), true);
                tls = secured;
                secured.setEnabledProtocols(protocols);
                secured.startHandshake();
                if (!trust.verify(service, secured.getSession())) {
                    throw new SSLHandshakeException("Direct TLS identity verification failed");
                }
                secured.setSoTimeout(0);
                current = this;
                connected = true;
            } finally {
                if (!connected) close();
            }
        }

        private SSLSocket verifiedSocket() throws IOException {
            var socket = tls;
            if (socket == null || current != this || socket.isClosed()) throw new IOException("Direct TLS is not established");
            return socket;
        }

        @Override public InputStream getInputStream() throws IOException { return verifiedSocket().getInputStream(); }
        @Override public OutputStream getOutputStream() throws IOException { return verifiedSocket().getOutputStream(); }
        @Override public int getPort() { return transport.getPort(); }
        @Override public boolean isClosed() { return transport.isClosed(); }
        @Override public boolean isConnected() { return current == this && transport.isConnected(); }

        @Override public void close() throws IOException {
            var socket = tls;
            try {
                if (socket != null) socket.close();
            } finally {
                transport.close();
            }
        }
    }
}
