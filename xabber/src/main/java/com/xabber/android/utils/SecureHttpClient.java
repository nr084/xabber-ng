/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.utils;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.TlsVersion;

/** Platform certificate trust and hostname verification, shared by attachment transfers. */
public final class SecureHttpClient {
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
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

    private SecureHttpClient() { }
    public static OkHttpClient getClient() { return CLIENT; }
}
