/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.utils;

import com.xabber.android.BuildConfig;
import com.xabber.android.data.Application;

import java.io.File;
import java.io.IOException;
import java.util.zip.ZipFile;

public final class InstalledApk {
    private static volatile String suffix;

    private InstalledApk() { }

    public static String suffix() {
        if (!BuildConfig.DETECT_APK_ABI) return BuildConfig.APK_SUFFIX;
        String cached = suffix;
        if (cached != null) return cached;
        try {
            cached = suffixOf(new File(Application.getInstance().getApplicationInfo().sourceDir));
            suffix = cached;
            return cached;
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read the installed APK", error);
        }
    }

    public static String suffixOf(File file) throws IOException {
        try (ZipFile apk = new ZipFile(file)) {
            return suffixFor(apk);
        }
    }

    static String suffixFor(ZipFile apk) {
        String[] abis = {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"};
        String[] variants = {"-arm8a", "-arm7a", "-x86", "-x86_64"};
        int count = 0;
        String variant = "";
        for (int i = 0; i < abis.length; i++) {
            if (apk.getEntry("lib/" + abis[i] + "/libgojni.so") == null) continue;
            count++;
            variant = variants[i];
        }
        if (count == 1) return variant;
        if (count == abis.length) return "";
        throw new IllegalStateException("Unexpected set of native libraries in APK");
    }
}
