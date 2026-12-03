package com.xabber.android.service;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

/** Hostile filenames arrive over XMPP and from external Android document providers. */
public class AttachmentStorageTest {
    @Test public void traversalCannotEscapeAttachmentDirectory() {
        String safe = AttachmentStorage.safeFileName("../../databases/accounts.db");
        assertFalse(safe.contains("/"));
        assertFalse(safe.contains("\\"));
        assertFalse(safe.startsWith("."));
        assertEquals("_.._databases_accounts.db", safe);
    }

    @Test public void controlCharactersAndWindowsSeparatorsAreRemoved() {
        assertEquals("a_b_c_.jpg", AttachmentStorage.safeFileName("a\\b\nc\u0000.jpg"));
    }

    @Test public void missingAndDotOnlyNamesHaveSafeFallback() {
        assertEquals("attachment", AttachmentStorage.safeFileName(null));
        assertEquals("attachment", AttachmentStorage.safeFileName("..."));
        assertEquals("attachment", AttachmentStorage.safeFileName("  "));
    }

    @Test public void unicodeIsKeptWithoutBreakingUtf8FileNameLimit() {
        String original = "фотография-😀.jpg";
        assertEquals(original, AttachmentStorage.safeFileName(original));
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 500; i++) huge.append("😀");
        String safe = AttachmentStorage.safeFileName(huge.toString());
        assertTrue(safe.getBytes(StandardCharsets.UTF_8).length <= 180);
        assertEquals(0, safe.length() % 2);
    }
}
