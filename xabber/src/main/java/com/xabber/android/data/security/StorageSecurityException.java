/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

/** A fail-closed storage error. Messages must never include credentials or key bytes. */
public final class StorageSecurityException extends IllegalStateException {
    public StorageSecurityException(String message) { super(message); }
    public StorageSecurityException(String message, Throwable cause) { super(message, cause); }
}
