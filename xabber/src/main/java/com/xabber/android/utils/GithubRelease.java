/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.utils;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Release and asset naming rules for the standalone GitHub distribution. */
public final class GithubRelease {
    public static final String FEED = "https://api.github.com/repos/nr084/xabber-ng/releases?per_page=1";
    private static final String DOWNLOAD = "https://github.com/nr084/xabber-ng/releases/download/";
    private static final Pattern VERSION = Pattern.compile(
            "([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:-(alpha|beta|rc)(?:\\.?([0-9]+))?)?");

    private GithubRelease() { }

    public static final class MissingVariantException extends IllegalArgumentException {
        private MissingVariantException() { super("Release lacks installed APK variant"); }
    }

    private static Matcher parse(String version) {
        Matcher match = VERSION.matcher(version);
        if (!match.matches()) throw new IllegalArgumentException("Invalid release version");
        return match;
    }

    private static int stage(String qualifier) {
        if (qualifier == null) return 3;
        if ("rc".equals(qualifier)) return 2;
        if ("beta".equals(qualifier)) return 1;
        return 0;
    }

    private static BigInteger number(String value) {
        return value == null ? BigInteger.ZERO : new BigInteger(value);
    }

    static int compare(String left, String right) {
        Matcher a = parse(left);
        Matcher b = parse(right);
        for (int i = 1; i <= 3; i++) {
            int order = number(a.group(i)).compareTo(number(b.group(i)));
            if (order != 0) return order;
        }
        int order = Integer.compare(stage(a.group(4)), stage(b.group(4)));
        return order == 0 ? number(a.group(5)).compareTo(number(b.group(5))) : order;
    }

    public static String assetName(String version) {
        parse(version);
        return "xabber-ng-" + version + "-apk" + com.xabber.android.BuildConfig.APK_SUFFIX + ".apk";
    }

    /** Returns the verified asset URL, or null when there is no newer published release. */
    public static String findUpdate(String json, String installed) {
        for (JsonElement entry : JsonParser.parseString(json).getAsJsonArray()) {
            JsonObject release = entry.getAsJsonObject();
            if (release.get("draft").getAsBoolean()) continue;
            String tag = release.get("tag_name").getAsString();
            if (!tag.startsWith("v")) throw new IllegalArgumentException("Invalid release tag");
            String version = tag.substring(1);
            if (compare(version, installed) <= 0) return null;
            String name = assetName(version);
            String expected = DOWNLOAD + tag + "/" + name;
            for (JsonElement element : release.getAsJsonArray("assets")) {
                JsonObject asset = element.getAsJsonObject();
                if (!name.equals(asset.get("name").getAsString())) continue;
                if (expected.equals(asset.get("browser_download_url").getAsString())) return expected;
                throw new IllegalArgumentException("Invalid release APK URL");
            }
            throw new MissingVariantException();
        }
        return null;
    }
}
