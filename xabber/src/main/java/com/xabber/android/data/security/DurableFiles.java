/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.File;
import java.io.FileDescriptor;

public final class DurableFiles {
    private DurableFiles() { }
    public static void syncDirectory(File directory) {
        FileDescriptor descriptor = null;
        try {
            descriptor = Os.open(directory.getAbsolutePath(), OsConstants.O_RDONLY, 0);
            Os.fsync(descriptor);
        } catch (ErrnoException e) {
            throw new StorageSecurityException("Cannot commit encrypted storage metadata safely", e);
        } finally {
            if (descriptor != null) {
                try { Os.close(descriptor); } catch (ErrnoException ignored) { }
            }
        }
    }
}
