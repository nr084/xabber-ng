package com.xabber.android.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class GithubReleaseTest {
    private static final String VERSION = "0.5.0";
    private static final String APK = "xabber-ng-" + VERSION + "-apk" + com.xabber.android.BuildConfig.APK_SUFFIX + ".apk";
    private static final String URL = "https://github.com/nr084/xabber-ng/releases/download/v" + VERSION + "/" + APK;

    private String feed(boolean draft, String name, String url) {
        return "{\"draft\":" + draft + ",\"prerelease\":false,\"tag_name\":\"v" + VERSION
                + "\",\"assets\":[{\"name\":\"" + name + "\",\"browser_download_url\":\"" + url + "\"}]}";
    }

    private String multiAssetFeed(boolean includeInstalledVariant) {
        com.google.gson.JsonArray assets = new com.google.gson.JsonArray();
        for (String suffix : new String[]{"-arm8a", "-arm7a", "", "-x86_64", "-x86"}) {
            String name = "xabber-ng-" + VERSION + "-apk" + suffix + ".apk";
            if (!includeInstalledVariant && name.equals(APK)) continue;
            com.google.gson.JsonObject asset = new com.google.gson.JsonObject();
            asset.addProperty("name", name);
            asset.addProperty("browser_download_url", URL.substring(0, URL.lastIndexOf('/') + 1) + name);
            assets.add(asset);
        }
        com.google.gson.JsonObject release = new com.google.gson.JsonObject();
        release.addProperty("tag_name", "v" + VERSION);
        release.addProperty("draft", false);
        release.addProperty("prerelease", false);
        release.add("assets", assets);
        return release.toString();
    }

    @Test public void selectsInstalledVariantAmongAllArchitectures() {
        assertEquals(URL, GithubRelease.findUpdate(multiAssetFeed(true), "0.1.0"));
    }

    @Test(expected = GithubRelease.MissingVariantException.class) public void rejectsReleaseMissingInstalledVariant() {
        GithubRelease.findUpdate(multiAssetFeed(false), "0.1.0");
    }

    @Test public void acceptsStableReleaseForBeta() {
        assertEquals(URL, GithubRelease.findUpdate(feed(false, APK, URL), "0.5.0-beta01"));
    }
    @Test public void ignoresPrereleaseFlagAndPrereleaseTag() {
        String release = feed(false, APK, URL);
        assertNull(GithubRelease.findUpdate(release.replace("\"prerelease\":false", "\"prerelease\":true"), "0.1.0"));
        assertNull(GithubRelease.findUpdate(release.replace("\"v0.5.0\"", "\"v0.5.0-beta01\""), "0.1.0"));
    }
    @Test public void ignoresDraftAndOlderAndEqualVersions() {
        assertNull(GithubRelease.findUpdate(feed(true, APK, URL), "0.1.0-alpha01"));
        assertNull(GithubRelease.findUpdate(feed(false, APK, URL), VERSION));
        assertNull(GithubRelease.findUpdate(feed(false, APK, URL), "0.5.1"));
    }
    @Test public void ordersNumericComponentsAndPrereleaseStages() {
        assertTrue(GithubRelease.compare("0.8.8.1", "0.8.8") > 0);
        assertTrue(GithubRelease.compare("0.8.9", "0.8.8.1") > 0);
        assertTrue(GithubRelease.compare("0.10.0", "0.9.9") > 0);
        assertTrue(GithubRelease.compare("0.5.0-beta10", "0.5.0-beta.2") > 0);
        assertTrue(GithubRelease.compare("0.5.0-rc1", "0.5.0-beta01") > 0);
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsForeignUrl() {
        GithubRelease.findUpdate(feed(false, APK, "https://example.org/" + APK), "0.1.0");
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsOtherChannel() {
        GithubRelease.findUpdate(feed(false, APK.replace("-apk", "-play"), URL), "0.1.0");
    }
}
