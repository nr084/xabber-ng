/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smack.util.XmlStringBuilder;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.impl.JidCreate;

final class MonoclesPqText {
    private static final String PADDING_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    private static final int MAX_PAYLOAD_BYTES = 1024 * 1024 - 16;
    private static final String NS = "urn:xmpp:sce:1";
    private static final Duration CLOCK_SKEW = Duration.ofDays(7);

    private MonoclesPqText() {}

    static byte[] encode(EntityBareJid sender, EntityBareJid recipient, String body,
            Instant time, SecureRandom random) throws IOException {
        var start = new XmlStringBuilder();
        start.halfOpenElement("envelope").xmlnsAttribute(NS).rightAngleBracket()
                .openElement("content").halfOpenElement("body").xmlnsAttribute("jabber:client")
                .rightAngleBracket().escape(body).closeElement("body").closeElement("content").openElement("rpad");
        var end = new XmlStringBuilder();
        end.closeElement("rpad").halfOpenElement("time")
                .attribute("stamp", time.truncatedTo(ChronoUnit.SECONDS).toString()).closeEmptyElement()
                .halfOpenElement("from").attribute("jid", sender.toString()).closeEmptyElement()
                .halfOpenElement("to").attribute("jid", recipient.toString()).closeEmptyElement()
                .closeElement("envelope");
        String prefix = start.toString();
        String suffix = end.toString();
        int length = prefix.getBytes(StandardCharsets.UTF_8).length + suffix.getBytes(StandardCharsets.UTF_8).length;
        if (length >= MAX_PAYLOAD_BYTES) throw new IOException("Monocles PQ text is too large");
        int paddedLength = paddedLength(length);
        if (paddedLength > MAX_PAYLOAD_BYTES) throw new IOException("Monocles PQ text is too large");
        var padded = new StringBuilder(prefix);
        for (int i = length; i < paddedLength; i++) {
            padded.append(PADDING_ALPHABET.charAt(random.nextInt(PADDING_ALPHABET.length())));
        }
        return padded.append(suffix).toString().getBytes(StandardCharsets.UTF_8);
    }

    // stanzaTime comes from a trusted archive or delay, or from the local receive clock.
    static String decode(byte[] plaintext, EntityBareJid sender, EntityBareJid recipient,
            Instant stanzaTime, Instant receivedAt) throws Exception {
        if (plaintext.length > MAX_PAYLOAD_BYTES) throw new IOException("Monocles PQ text is too large");
        var parser = PacketParserUtils.getParserFor(StandardCharsets.UTF_8.newDecoder()
                .decode(ByteBuffer.wrap(plaintext)).toString());
        if (!"envelope".equals(parser.getName()) || !NS.equals(parser.getNamespace())) {
            throw new IOException("Invalid Monocles PQ text envelope");
        }
        var envelope = StandardExtensionElementProvider.INSTANCE.parse(parser, parser.getDepth(), XmlEnvironment.EMPTY);
        var from = required(envelope, "from", NS);
        var to = required(envelope, "to", NS);
        if (!sender.equals(JidCreate.entityBareFrom(requiredAttribute(from, "jid")))
                || !recipient.equals(JidCreate.entityBareFrom(requiredAttribute(to, "jid")))) {
            throw new IOException("Monocles PQ text envelope address mismatch");
        }
        var time = required(envelope, "time", NS);
        try {
            Instant sent = Instant.parse(requiredAttribute(time, "stamp"));
            if (sent.isAfter(receivedAt.plus(CLOCK_SKEW))
                    || Duration.between(stanzaTime, sent).abs().compareTo(CLOCK_SKEW) > 0) {
                throw new IOException("Monocles PQ text envelope time mismatch");
            }
        } catch (DateTimeParseException invalid) {
            throw new IOException("Invalid Monocles PQ text timestamp", invalid);
        }
        required(envelope, "rpad", NS);
        var body = required(required(envelope, "content", NS), "body", "jabber:client");
        if (!body.getElements().isEmpty()) throw new IOException("Invalid Monocles PQ text body");
        return body.getText() == null ? "" : body.getText();
    }

    private static StandardExtensionElement required(StandardExtensionElement parent, String name, String namespace)
            throws IOException {
        StandardExtensionElement found = null;
        for (var field : parent.getElements()) {
            if (!name.equals(field.getElementName()) || !namespace.equals(field.getNamespace())) continue;
            if (found != null) throw new IOException("Duplicate Monocles PQ text field: " + name);
            found = field;
        }
        if (found == null) throw new IOException("Missing Monocles PQ text field: " + name);
        return found;
    }

    private static String requiredAttribute(StandardExtensionElement field, String name) throws IOException {
        String value = field.getAttributeValue(name);
        if (value == null || value.isEmpty()) throw new IOException("Missing Monocles PQ text attribute: " + name);
        return value;
    }

    static int paddedLength(int length) {
        int value = length + 1;
        int exponent = 31 - Integer.numberOfLeadingZeros(value);
        int mask = exponent == 0 ? 0
                : (1 << (exponent - (32 - Integer.numberOfLeadingZeros(exponent)))) - 1;
        int padme = (value + mask) & ~mask;
        return (padme + 255) & ~255;
    }
}
