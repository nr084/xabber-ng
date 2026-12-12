/*
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 * Modified for xabber-ng, 2026. SPDX-License-Identifier: GPL-3.0-only
 * This program is distributed without any warranty. See LICENSE.
 */
package com.xabber.android.ui.activity;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import com.xabber.android.utils.GithubRelease;
import com.xabber.android.utils.InstalledApk;
import com.xabber.android.utils.SecureHttpClient;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.InputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Request;
import okhttp3.Response;

import androidx.appcompat.widget.Toolbar;

import com.xabber.android.BuildConfig;
import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

/** Product identity and preserved upstream attribution. */
public class AboutActivity extends ManagedActivity {
    private static final int INSTALL_PERMISSION = 491;
    private Call updateCall;
    private File pendingApk;
    public static Intent createIntent(Context context) {
        return new Intent(context, AboutActivity.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? R.style.ThemeDark : R.style.Theme);
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        setContentView(R.layout.activity_about);
        if (savedInstanceState != null && savedInstanceState.containsKey("pendingUpdate")) {
            String name = savedInstanceState.getString("pendingUpdate");
            if (name != null && name.matches("xabber-ng-[0-9]+(?:[.][0-9]+){2,3}-apk"
                    + java.util.regex.Pattern.quote(InstalledApk.suffix()) + "[.]apk")) {
                pendingApk = new File(new File(getCacheDir(), "updates"), name);
            }
        }

        Toolbar toolbar = findViewById(R.id.toolbar_default);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_left);
        if (toolbar.getNavigationIcon() != null) {
            android.content.res.TypedArray values = obtainStyledAttributes(
                    new int[]{android.R.attr.textColorPrimary});
            int tint = values.getColor(0, 0xFF18233A);
            values.recycle();
            toolbar.getNavigationIcon().mutate().setTint(tint);
        }
        toolbar.setNavigationContentDescription(R.string.ng_back);
        toolbar.setNavigationOnClickListener(view -> finish());
        String suffix = InstalledApk.suffix();
        String apkVariant = suffix.isEmpty()
                ? getString(R.string.ng_apk_universal)
                : "APK" + suffix.toUpperCase(java.util.Locale.ROOT);
        ((TextView) findViewById(R.id.about_version))
                .setText(getString(R.string.ng_about_version_variant, BuildConfig.VERSION_NAME, apkVariant));
        String buildDate = LocalDate.parse(BuildConfig.BUILD_DATE).format(
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                        .withLocale(getResources().getConfiguration().getLocales().get(0)));
        ((TextView) findViewById(R.id.about_build_date))
                .setText(getString(R.string.ng_about_build_date, buildDate));
        findViewById(R.id.about_home).setOnClickListener(v -> open(getString(R.string.ng_homepage_url)));
        findViewById(R.id.about_update).setOnClickListener(v -> checkForUpdate());
        if (savedInstanceState == null && com.xabber.android.service.ReleaseCheckJob.REVIEW.equals(getIntent().getAction()))
            checkForUpdate();
        findViewById(R.id.about_github).setOnClickListener(v -> open("https://github.com/redsolution/xabber-android"));
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
            Toast.makeText(this, R.string.ng_cannot_open_link, Toast.LENGTH_LONG).show();
        }
    }

    private void checkForUpdate() {
        findViewById(R.id.about_update_status).setVisibility(android.view.View.GONE);
        findViewById(R.id.about_update).setEnabled(false);
        updateCall = SecureHttpClient.getClient().newCall(new Request.Builder().url(GithubRelease.FEED).build());
        updateCall.timeout().timeout(20, TimeUnit.SECONDS);
        updateCall.enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException error) {
                if (!call.isCanceled()) logTransferFailure(error);
                showUpdate(null, R.string.ng_update_failed);
            }
            @Override public void onResponse(Call call, Response response) {
                try (Response received = response) {
                    if (!received.isSuccessful() || received.body() == null) {
                        android.util.Log.w("XabberUpdate", "Release feed HTTP " + received.code());
                        showUpdate(null, R.string.ng_update_failed);
                        return;
                    }
                    String asset = GithubRelease.findUpdate(received.body().string(), BuildConfig.VERSION_NAME);
                    showUpdate(asset, R.string.ng_update_current);
                } catch (GithubRelease.MissingVariantException error) {
                    showUpdate(null, R.string.ng_update_variant_missing);
                } catch (IOException | RuntimeException error) {
                    showUpdate(null, R.string.ng_update_failed);
                }
            }
        });
    }

    private static void logTransferFailure(IOException error) {
        StringBuilder types = new StringBuilder("Transfer failed");
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            types.append(" / ").append(cause.getClass().getSimpleName());
            if (cause instanceof java.security.cert.CertPathValidatorException) {
                types.append(" (").append(((java.security.cert.CertPathValidatorException) cause).getReason()).append(')');
            }
        }
        android.util.Log.w("XabberUpdate", types.toString());
    }

    private void showUpdate(String asset, int statusText) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            ((android.widget.Button) findViewById(R.id.about_update)).setText(R.string.ng_about_update);
            findViewById(R.id.about_update).setEnabled(true);
            if (asset == null) {
                android.widget.TextView status = findViewById(R.id.about_update_status);
                status.setText(statusText);
                status.setVisibility(android.view.View.VISIBLE);
                return;
            }
            File cached = downloadedApk(asset);
            if (cached.isFile()) {
                pendingApk = cached;
                offerInstallation(releaseVersion(asset));
                return;
            }
            new AlertDialog.Builder(this).setTitle(getString(R.string.ng_update_found_version, releaseVersion(asset)))
                    .setMessage(R.string.ng_update_install)
                    .setPositiveButton(R.string.ng_update_download, (dialog, button) -> downloadUpdate(asset))
                    .setNegativeButton(android.R.string.cancel, null).show();
        });
    }

    private static String releaseVersion(String asset) {
        var segments = Uri.parse(asset).getPathSegments();
        return segments.get(segments.size() - 2).substring(1);
    }

    private File downloadedApk(String asset) {
        return new File(new File(getCacheDir(), "updates"), GithubRelease.assetName(releaseVersion(asset)));
    }

    private void offerInstallation(String version) {
        TextView status = findViewById(R.id.about_update_status);
        status.setText(getString(R.string.ng_update_ready, version));
        status.setVisibility(android.view.View.VISIBLE);
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.ng_update_found_version, version))
                .setMessage(getString(R.string.ng_update_ready, version))
                .setPositiveButton(R.string.ng_update_install_now, (dialog, button) -> requestInstallation())
                .setNeutralButton(R.string.ng_update_later, null)
                .setNegativeButton(android.R.string.cancel, (dialog, button) -> {
                    discardPending();
                    status.setVisibility(android.view.View.GONE);
                }).show();
    }

    private void requestInstallation() {
        if (getPackageManager().canRequestPackageInstalls()) {
            installPending();
            return;
        }
        try {
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())), INSTALL_PERMISSION);
        } catch (ActivityNotFoundException | SecurityException error) {
            showUpdate(null, R.string.ng_update_failed);
        }
    }

    private void downloadUpdate(String asset) {
        File cached = downloadedApk(asset);
        if (cached.isFile()) {
            pendingApk = cached;
            offerInstallation(releaseVersion(asset));
            return;
        }
        android.widget.Button button = findViewById(R.id.about_update);
        button.setEnabled(false);
        button.setText(getString(R.string.ng_update_progress_unknown, 0L));
        updateCall = SecureHttpClient.getClient().newBuilder().followRedirects(true)
                .followSslRedirects(false).build().newCall(new Request.Builder().url(asset).build());
        updateCall.enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException error) {
                if (!call.isCanceled()) logTransferFailure(error);
                showUpdate(null, R.string.ng_update_failed);
            }

            @Override public void onResponse(Call call, Response response) {
                File apk = null;
                try (Response received = response) {
                    var body = received.body();
                    if (!received.isSuccessful() || body == null) throw new IOException();
                    File dir = new File(getCacheDir(), "updates");
                    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                    apk = File.createTempFile("release-", ".apk", dir);
                    long total = body.contentLength();
                    showDownloadProgress(call, 0, total);
                    try (InputStream input = body.byteStream();
                         FileOutputStream out = new FileOutputStream(apk)) {
                        byte[] buffer = new byte[32768];
                        long size = 0;
                        long lastUpdate = android.os.SystemClock.elapsedRealtime();
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            size += count;
                            if (size > 256L * 1024 * 1024) throw new IOException();
                            out.write(buffer, 0, count);
                            long now = android.os.SystemClock.elapsedRealtime();
                            if (now - lastUpdate >= 250) {
                                showDownloadProgress(call, size, total);
                                lastUpdate = now;
                            }
                        }
                        showDownloadProgress(call, size, total);
                    }
                    PackageManager pm = getPackageManager();
                    PackageInfo candidate = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
                    PackageInfo installed = pm.getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES);
                    if (candidate == null || !getPackageName().equals(candidate.packageName)
                            || candidate.versionCode <= installed.versionCode || candidate.signatures == null
                            || candidate.signatures.length != 1
                            || !Arrays.equals(candidate.signatures, installed.signatures)
                            || !asset.endsWith("/" + GithubRelease.assetName(candidate.versionName))
                            || !InstalledApk.suffix().equals(InstalledApk.suffixOf(apk))) {
                        throw new IOException("Unexpected update package");
                    }
                    File ready = downloadedApk(asset);
                    if (!apk.renameTo(ready)) throw new IOException("Cannot save verified update");
                    runOnUiThread(() -> {
                        if (isDestroyed() || isFinishing()) return;
                        button.setEnabled(true);
                        button.setText(R.string.ng_about_update);
                        pendingApk = ready;
                        offerInstallation(releaseVersion(asset));
                    });
                } catch (IOException | RuntimeException | PackageManager.NameNotFoundException error) {
                    if (apk != null) apk.delete();
                    showUpdate(null, R.string.ng_update_failed);
                }
            }
        });
    }

    private void discardPending() {
        if (pendingApk != null) {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", pendingApk);
            revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            pendingApk.delete();
        }
        pendingApk = null;
    }

    private void installPending() {
        if (pendingApk == null || !pendingApk.isFile()) {
            discardPending();
            showUpdate(null, R.string.ng_update_download_again);
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", pendingApk);
            Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(Intent.EXTRA_RETURN_RESULT, true);
            // Android 8 forwards the intent to InstallStaging without the URI grant.
            if (android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.O_MR1) {
                android.content.pm.ResolveInfo installer = getPackageManager().resolveActivity(install,
                        PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
                if (installer == null) throw new ActivityNotFoundException();
                install.setPackage(installer.activityInfo.packageName);
                grantUriPermission(installer.activityInfo.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
            startActivityForResult(install, INSTALL_PERMISSION + 1);
        } catch (ActivityNotFoundException | SecurityException error) {
            showUpdate(null, R.string.ng_update_failed);
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == INSTALL_PERMISSION) {
            if (getPackageManager().canRequestPackageInstalls()) installPending();
            else {
                showUpdate(null, R.string.ng_update_permission_denied);
            }
        } else if (requestCode == INSTALL_PERMISSION + 1) {
            if (resultCode == RESULT_OK) discardPending();
            if (resultCode != RESULT_OK) {
                showUpdate(null, resultCode == RESULT_CANCELED
                        ? R.string.ng_update_cancelled : R.string.ng_update_install_failed);
            }
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (pendingApk != null) state.putString("pendingUpdate", pendingApk.getName());
    }

    private void showDownloadProgress(Call call, long downloaded, long total) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || call.isCanceled() || updateCall != call) return;
            android.widget.Button button = findViewById(R.id.about_update);
            button.setText(total >= 0
                    ? getString(R.string.ng_update_progress, downloaded / 1024, total / 1024)
                    : getString(R.string.ng_update_progress_unknown, downloaded / 1024));
        });
    }

    @Override protected void onDestroy() {
        if (updateCall != null) updateCall.cancel();
        super.onDestroy();
    }
}
