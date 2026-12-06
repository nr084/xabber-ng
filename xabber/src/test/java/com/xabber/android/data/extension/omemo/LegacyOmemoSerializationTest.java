package com.xabber.android.data.extension.omemo;

import org.junit.Test;
import org.whispersystems.libsignal.IdentityKeyPair;
import org.whispersystems.libsignal.util.KeyHelper;

import static org.junit.Assert.assertArrayEquals;

public class LegacyOmemoSerializationTest {
    @Test
    public void restoresSerializedIdentityWithModernProtobufOnRuntimeClasspath() throws Exception {
        IdentityKeyPair identity = KeyHelper.generateIdentityKeyPair();
        byte[] storedIdentity = identity.serialize();
        assertArrayEquals(storedIdentity, new IdentityKeyPair(storedIdentity).serialize());
        Class.forName("com.google.protobuf.GeneratedMessageV3");
    }
}
