package com.xabber.android.data.connection;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import com.xabber.android.R;
import com.xabber.android.data.ActivityManager;
import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** XMPP-only trust decisions. Approval is confined to the current handshake unless explicitly remembered. */
final class ServerCertificateTrust implements X509TrustManager, CustomHostnameVerifier {
    private final X509TrustManager platform;
    private final AccountJid account;
    private final String domain;
    private final String scope;
    private final SharedPreferences preferences;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String approvedLeaf;


    ServerCertificateTrust(AccountJid account, ConnectionSettings settings) {
        this.account = account;
        domain = settings.getServerName().toString();
        String endpoint = settings.isCustomHostAndPort() ? settings.getHost() + ":" + settings.getPort() : "DNS";
        scope = digest((settings.getUserName() + "@" + domain + "\n" + domain + "\n" + endpoint)
                .getBytes(StandardCharsets.UTF_8));
        preferences = Application.getInstance().getSharedPreferences("xmpp_certificate_pins", Context.MODE_PRIVATE);
        try {
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init((KeyStore) null);
            for (TrustManager manager : factory.getTrustManagers()) {
                if (manager instanceof X509TrustManager) {
                    platform = (X509TrustManager) manager;
                    return;
                }
            }
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
        throw new IllegalStateException("Platform certificate verifier unavailable");
    }

    private static String digest(byte[] bytes) {
        try {
            return android.util.Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes),
                    android.util.Base64.NO_WRAP);
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }

    @Override public synchronized void checkServerTrusted(X509Certificate[] chain, String authType)
            throws CertificateException {
        approvedLeaf = null;
        if (chain == null || chain.length == 0) throw new CertificateException("Missing server certificate");
        String fingerprint = digest(chain[0].getEncoded());
        try {
            new android.net.http.X509TrustManagerExtensions(platform).checkServerTrusted(chain, authType, domain);
            if (!CustomDomainVerifier.matchesIdentity(domain, chain[0]))
                throw new CertificateException("Certificate identity or validity check failed");
        } catch (CertificateException error) {
            if (!fingerprint.equals(preferences.getString(scope, null)) && !ask(fingerprint))
                throw new DecisionRequired(error);
        }
        approvedLeaf = fingerprint;
    }

    static final class DecisionRequired extends CertificateException {
        DecisionRequired(CertificateException cause) { super("Server certificate needs confirmation", cause); }

        static boolean caused(Throwable error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof DecisionRequired) return true;
            }
            return false;
        }
    }

    private boolean ask(String fingerprint) {
        if (Looper.myLooper() == Looper.getMainLooper()) return false;
        java.util.concurrent.CompletableFuture<Integer> answer = new java.util.concurrent.CompletableFuture<>();
        java.util.concurrent.atomic.AtomicReference<AlertDialog> visible = new java.util.concurrent.atomic.AtomicReference<>();
        ui.post(new Runnable() {
            @Override public void run() {
                if (answer.isDone()) return;
                Activity activity = ActivityManager.getInstance().getResumedActivity();
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                    ui.postDelayed(this, 250);
                    return;
                }
                String[] choices = {activity.getString(R.string.ng_cert_once),
                        activity.getString(R.string.ng_cert_remember), activity.getString(R.string.ng_cert_cancel)};
                android.widget.TextView detail = new android.widget.TextView(activity);
                int padding = (int) (24 * activity.getResources().getDisplayMetrics().density);
                detail.setPadding(padding, padding, padding, padding / 2);
                detail.setText(activity.getString(R.string.ng_cert_body, domain) + "\n\nSHA-256: " + fingerprint);
                AlertDialog dialog = new AlertDialog.Builder(activity).setCustomTitle(detail)
                        .setItems(choices, (ignored, choice) -> answer.complete(choice))
                        .setOnDismissListener(ignored -> answer.complete(2)).create();
                visible.set(dialog);
                dialog.show();
            }
        });
        try {
            int choice = answer.get(30, java.util.concurrent.TimeUnit.SECONDS);
            if (choice == 1) preferences.edit().putString(scope, fingerprint).apply();
            if (choice == 2 && account != null) ui.post(() -> AccountManager.getInstance().setEnabled(account, false));
            return choice == 0 || choice == 1;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException unavailable) {
            return false;
        } finally {
            answer.cancel(false);
            ui.post(() -> {
                AlertDialog dialog = visible.get();
                if (dialog != null && dialog.isShowing()) dialog.dismiss();
            });
        }
    }

    @Override public synchronized boolean verify(String name, SSLSession session) {
        if (!domain.equalsIgnoreCase(name) || approvedLeaf == null) return false;
        try {
            return approvedLeaf.equals(digest(session.getPeerCertificates()[0].getEncoded()));
        } catch (Exception invalid) { return false; }
    }

    @Override public boolean verify(String name, String target, SSLSession session) { return verify(name, session); }
    @Override public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
        platform.checkClientTrusted(chain, type);
    }
    @Override public X509Certificate[] getAcceptedIssuers() { return platform.getAcceptedIssuers(); }
}
