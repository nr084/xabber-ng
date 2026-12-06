package com.xabber.android.data.extension.httpfileupload;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.util.HexFormat;

import javax.crypto.AEADBadTagException;

import org.junit.Test;

public class EncryptedFileCipherTest {
    @Test
    public void aes256GcmIncludesTheTag() throws Exception {
        var parameters = new EncryptedFileCipher.Parameters(new byte[32], new byte[12]);
        byte[] ciphertext = parameters.encryptor().doFinal(new byte[16]);
        assertEquals("cea7403d4d606b6e074ec5d3baf39d18d0d1c8a799996bf0265b98b5d48ab919",
                HexFormat.of().formatHex(ciphertext));
        assertArrayEquals(new byte[16], parameters.decryptor().doFinal(ciphertext));
    }

    @Test
    public void rejectsTamperedCiphertextAndInvalidParameters() throws Exception {
        var parameters = EncryptedFileCipher.newParameters();
        byte[] ciphertext = parameters.encryptor().doFinal(new byte[]{1, 2, 3});
        ciphertext[0] ^= 1;

        assertThrows(AEADBadTagException.class, () -> parameters.decryptor().doFinal(ciphertext));
        assertThrows(IllegalArgumentException.class,
                () -> new EncryptedFileCipher.Parameters(new byte[16], new byte[12]));
        assertThrows(IllegalArgumentException.class,
                () -> new EncryptedFileCipher.Parameters(new byte[32], new byte[16]));
    }
}
