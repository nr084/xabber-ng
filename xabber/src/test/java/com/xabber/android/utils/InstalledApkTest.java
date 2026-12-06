/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.utils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;

public class InstalledApkTest {
    @Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test public void identifiesEachStandaloneApkAndTheUniversalApk() throws IOException {
        assertEquals("-arm8a", identify("arm64-v8a"));
        assertEquals("-arm7a", identify("armeabi-v7a"));
        assertEquals("-x86", identify("x86"));
        assertEquals("-x86_64", identify("x86_64"));
        assertEquals("", identify("arm64-v8a", "armeabi-v7a", "x86", "x86_64"));
    }

    @Test(expected = IllegalStateException.class)
    public void doesNotSelectUniversalUpdateForAnIncompleteApk() throws IOException {
        identify("arm64-v8a", "armeabi-v7a");
    }

    private String identify(String... abis) throws IOException {
        File archive = temporaryFolder.newFile();
        try (ZipOutputStream output = new ZipOutputStream(new FileOutputStream(archive))) {
            for (String abi : abis) {
                output.putNextEntry(new ZipEntry("lib/" + abi + "/libgojni.so"));
                output.closeEntry();
            }
        }
        try (ZipFile apk = new ZipFile(archive)) {
            return InstalledApk.suffixFor(apk);
        }
    }
}
