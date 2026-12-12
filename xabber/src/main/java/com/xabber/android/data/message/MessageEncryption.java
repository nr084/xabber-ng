package com.xabber.android.data.message;

public enum MessageEncryption {
    OTR, OMEMO, OMEMO_2, OMEMO_2_PQ;

    public static MessageEncryption fromStoredValue(String value) {
        if (value == null) return null;
        try {
            return valueOf(value);
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
