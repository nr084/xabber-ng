package com.xabber.android.utils;

import org.junit.Test;
import static org.junit.Assert.*;

public class GithubReleaseTest {
    private static final String VERSION = "0.5.0-beta01";
    private static final String APK = "xabber-ng-" + VERSION + "-apk.apk";
    private static final String URL = "https://github.com/nr084/xabber-ng/releases/download/v" + VERSION + "/" + APK;

    private String feed(boolean draft, String name, String url) {
        return "[{\"draft\":" + draft + ",\"tag_name\":\"v" + VERSION
                + "\",\"assets\":[{\"name\":\"" + name + "\",\"browser_download_url\":\"" + url + "\"}]}]";
    }

    @Test public void acceptsPublishedBetaForAlpha() {
        assertEquals(URL, GithubRelease.findUpdate(feed(false, APK, URL), "0.1.0-alpha01"));
    }
    @Test public void ignoresDraftAndOlderAndEqualVersions() {
        assertNull(GithubRelease.findUpdate(feed(true, APK, URL), "0.1.0-alpha01"));
        assertNull(GithubRelease.findUpdate(feed(false, APK, URL), VERSION));
        assertNull(GithubRelease.findUpdate(feed(false, APK, URL), "0.5.0"));
    }
    @Test public void ordersNumericComponentsAndPrereleaseStages() {
        assertTrue(GithubRelease.compare("0.10.0", "0.9.9") > 0);
        assertTrue(GithubRelease.compare("0.5.0-beta10", "0.5.0-beta.2") > 0);
        assertTrue(GithubRelease.compare("0.5.0-rc1", VERSION) > 0);
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsForeignUrl() {
        GithubRelease.findUpdate(feed(false, APK, "https://example.org/" + APK), "0.1.0");
    }
    @Test(expected = IllegalArgumentException.class) public void rejectsOtherChannel() {
        GithubRelease.findUpdate(feed(false, APK.replace("-apk.", "-play."), URL), "0.1.0");
    }
}
