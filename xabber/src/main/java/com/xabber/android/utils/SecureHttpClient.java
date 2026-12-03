/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.utils;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.TlsVersion;

/** Platform certificate trust and hostname verification, shared by attachment transfers. */
public final class SecureHttpClient {
    private static final OkHttpClient CLIENT = platformTlsBuilder()
            .connectionSpecs(Collections.singletonList(new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                    .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2).build()))
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.MINUTES)
            .addInterceptor(chain -> {
                if (!chain.request().url().isHttps()) throw new IOException("HTTPS is required");
                return chain.proceed(chain.request());
            })
            .build();

    private static OkHttpClient.Builder platformTlsBuilder() {
        try {
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init((KeyStore) null);
            for (TrustManager manager : factory.getTrustManagers()) {
                if (manager instanceof X509TrustManager) {
                    SSLContext tls = SSLContext.getInstance("TLS");
                    // HTTP transfers use server authentication only. On API 26 a null
                    // client-key array triggers an unnecessary default BKS store lookup.
                    tls.init(new KeyManager[0], new TrustManager[]{manager}, null);
                    return new OkHttpClient.Builder().sslSocketFactory(tls.getSocketFactory(), (X509TrustManager) manager);
                }
            }
            throw new IllegalStateException("Platform X509 trust manager unavailable");
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Platform TLS unavailable", error);
        }
    }

    private SecureHttpClient() { }
    public static OkHttpClient getClient() { return CLIENT; }
}
