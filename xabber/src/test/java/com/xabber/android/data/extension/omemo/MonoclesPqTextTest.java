/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import org.junit.Test;
import org.jxmpp.jid.impl.JidCreate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class MonoclesPqTextTest {
    @Test public void decodesArchivedTextOnlyForItsAuthenticatedAddressesAndTime() throws Exception {
        var sender = JidCreate.entityBareFrom("alice@example.test");
        var recipient = JidCreate.entityBareFrom("bob@example.test");
        var other = JidCreate.entityBareFrom("eve@example.test");
        var time = Instant.parse("2026-05-27T12:34:56Z");
        var later = time.plusSeconds(8 * 86400);
        byte[] encoded = MonoclesPqText.encode(sender, recipient, "Привет <&>", time, new SecureRandom());
        assertEquals("Привет <&>", MonoclesPqText.decode(encoded, sender, recipient, time, later));
        assertThrows(java.io.IOException.class, () -> MonoclesPqText.decode(encoded, other, recipient, time, later));
        assertThrows(java.io.IOException.class, () -> MonoclesPqText.decode(encoded, sender, other, time, later));
        assertThrows(java.io.IOException.class, () -> MonoclesPqText.decode(encoded, sender, recipient, later, later));
        assertThrows(java.io.IOException.class, () -> MonoclesPqText.decode(
                encoded, sender, recipient, time, time.minusSeconds(8 * 86400)));
    }

    @Test public void padsUtf8EnvelopeAndEscapesTheBody() throws Exception {
        var sender = JidCreate.entityBareFrom("alice@example.test");
        var recipient = JidCreate.entityBareFrom("bob@example.test");
        var time = Instant.parse("2026-05-27T12:34:56Z");
        byte[] encoded = MonoclesPqText.encode(sender, recipient, "Привет <&>", time, new SecureRandom());
        String xml = new String(encoded, StandardCharsets.UTF_8);
        assertTrue(xml.contains("Привет &lt;&amp;&gt;"));
        assertTrue(xml.contains("<time stamp='2026-05-27T12:34:56Z'/>"));
        assertTrue(xml.contains("<from jid='alice@example.test'/><to jid='bob@example.test'/>"));
        assertEquals(MonoclesPqText.paddedLength(xml.replaceAll("<rpad>[^<]+</rpad>", "<rpad></rpad>")
                .getBytes(StandardCharsets.UTF_8).length), encoded.length);
        assertEquals(256, MonoclesPqText.paddedLength(255));
        assertEquals(4352, MonoclesPqText.paddedLength(4096));
        assertEquals(67584, MonoclesPqText.paddedLength(65536));
    }
}
