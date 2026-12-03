package com.xabber.android.data.xaccount;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.xabber.android.data.http.ICrowdfundingApi;
import com.xabber.android.data.http.IPushApi;
import com.xabber.android.data.http.IXabberCom;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import retrofit2.Retrofit;
import retrofit2.adapter.rxjava.RxJavaCallAdapterFactory;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Compatibility boundary for legacy Xabber cloud DTOs and migration screens.
 * xabber-ng does not contact the former vendor's private REST services.
 * Reaching an old code path produces a normal asynchronous I/O failure before DNS.
 * No bodies, tokens, passwords or URL query parameters are ever logged here.
 */
public final class HttpApiManager {
    private HttpApiManager() {}

    private static final OkHttpClient DISABLED_LEGACY_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .addInterceptor(chain -> {
                throw new IOException("Legacy Xabber cloud services are not available in xabber-ng. Use an XMPP account.");
            }).build();
    private static final Gson JSON = new GsonBuilder()
            .registerTypeAdapter(AuthManager.ListClientSettingsDTO.class, new ClientSettingsDeserializer())
            .create();

    private static Retrofit legacy() {
        return new Retrofit.Builder().baseUrl("https://disabled.invalid/")
                .addCallAdapterFactory(RxJavaCallAdapterFactory.create())
                .addConverterFactory(GsonConverterFactory.create(JSON))
                .client(DISABLED_LEGACY_CLIENT).build();
    }
    private static final class Holder {
        static final Retrofit API = legacy();
        static final IXabberApi XABBER = API.create(IXabberApi.class);
        static final IXabberCom COM = API.create(IXabberCom.class);
        static final ICrowdfundingApi CROWD = API.create(ICrowdfundingApi.class);
        static final IPushApi PUSH = API.create(IPushApi.class);
    }
    public static IXabberApi getXabberApi() { return Holder.XABBER; }
    public static IXabberCom getXabberCom() { return Holder.COM; }
    public static ICrowdfundingApi getCrowdfundingApi() { return Holder.CROWD; }
    public static IPushApi getPushApi() { return Holder.PUSH; }
    public static Retrofit getRetrofit() { return Holder.API; }
}
