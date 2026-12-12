/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import org.junit.Test;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.sid.element.OriginIdElement;
import org.jxmpp.jid.impl.JidCreate;
import static org.junit.Assert.*;

public class OmemoEnvelopeTest {
    @Test public void recordsThePayloadProtocolAndIgnoresPlaintext() {
        assertNull(OmemoSessions.envelopeProtocol(original()));
        for (var entry : java.util.Map.of(
                OmemoEnvelope.NAMESPACE, com.xabber.android.data.message.MessageEncryption.OMEMO,
                OmemoEnvelope.OMEMO2_NAMESPACE, com.xabber.android.data.message.MessageEncryption.OMEMO_2,
                MonoclesPqDeviceList.NAMESPACE, com.xabber.android.data.message.MessageEncryption.OMEMO_2_PQ).entrySet()) {
            Message message = original();
            message.addExtension(StandardExtensionElement.builder("encrypted", entry.getKey()).build());
            assertEquals(entry.getValue(), OmemoSessions.envelopeProtocol(message));
            assertNull(OmemoSessions.decryptedProtocol(message));
        }
    }
    @Test
    public void detectsBothEncryptedWireFormatsBeforePlaintextHandling() throws Exception {
        Message plain = original();
        assertFalse(OmemoEnvelope.containsEncrypted(plain));

        Message legacy = original();
        legacy.addExtension(StandardExtensionElement.builder("encrypted", OmemoEnvelope.NAMESPACE).build());
        assertTrue(OmemoEnvelope.containsEncrypted(legacy));
        assertFalse(OmemoEnvelope.containsOmemo2(legacy));

        Message modern = PacketParserUtils.parseStanza(
                "<message xmlns='jabber:client' from='alice@example.org' type='chat'>"
                        + "<body>Unauthenticated fallback</body>"
                        + "<encrypted xmlns='urn:xmpp:omemo:2'><payload>ciphertext</payload></encrypted>"
                        + "</message>");
        assertEquals("Unauthenticated fallback", modern.getBody());
        assertTrue(OmemoEnvelope.containsEncrypted(modern));
        assertTrue(OmemoEnvelope.containsOmemo2(modern));
        assertNull(OmemoSessions.getInstance().decryptArchived(null, modern, null));
    }

    @Test
    public void modernCiphertextIsMarkedWithItsOwnProtocol() {
        Message wrapped = OmemoEnvelope.outgoing(original(), StandardExtensionElement
                .builder("encrypted", OmemoEnvelope.OMEMO2_NAMESPACE).build());
        assertTrue(OmemoEnvelope.containsOmemo2(wrapped));
        assertEquals(OmemoEnvelope.OMEMO2_NAMESPACE,
                org.jivesoftware.smackx.eme.element.ExplicitMessageEncryptionElement.from(wrapped)
                        .getEncryptionNamespace());
        assertFalse(wrapped.toXML().toString().contains("secret"));
    }

    private Message original() {
        Message m=new Message();m.setType(Message.Type.chat);m.setTo(JidCreate.fromOrThrowUnchecked("bob@example.org/phone"));m.setFrom(JidCreate.fromOrThrowUnchecked("alice@example.org/laptop"));m.setStanzaId("stable-id");
        m.setBody("secret body");m.setSubject("secret subject");m.setThread("secret thread");
        m.addExtension(StandardExtensionElement.builder("reference","urn:xmpp:reference:0").addAttribute("uri","https://files.example.org/secret-file").build());
        return m;
    }
    @Test public void outgoingContainsNoPlaintextOrAttachmentMetadata() {
        Message result=OmemoEnvelope.outgoing(original(),StandardExtensionElement.builder("encrypted",OmemoEnvelope.NAMESPACE).setText("ciphertext").build());
        String xml=result.toXML().toString();
        assertFalse(xml.contains("secret"));assertFalse(xml.contains("reference"));assertFalse(xml.contains("files.example.org"));
        assertTrue(xml.contains("ciphertext"));assertTrue(xml.contains("urn:xmpp:eme:0"));assertTrue(xml.contains("urn:xmpp:hints"));
        assertEquals("stable-id",result.getStanzaId());assertEquals("stable-id",result.getExtension(OriginIdElement.class).getId());
        assertEquals("bob@example.org",result.getTo().toString());
    }
    @Test public void decryptedContentDoesNotTrustOuterReferencesOrBody() {
        Message result=OmemoEnvelope.incoming(original(),"authenticated content");
        assertEquals("authenticated content",result.getBody());assertNull(result.getSubject());assertNull(result.getThread());
        assertFalse(result.toXML().toString().contains("secret"));assertFalse(result.hasExtension("reference","urn:xmpp:reference:0"));
    }
    @Test public void queuedRequiredMessagesCannotDowngradeAfterToggleOff() {
        assertTrue(OmemoEnvelope.requiresEncryption(true,false));assertTrue(OmemoEnvelope.requiresEncryption(false,true));
        assertTrue(OmemoEnvelope.requiresEncryption(true,true));assertFalse(OmemoEnvelope.requiresEncryption(false,false));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsWrongPayloadNamespace() {
        OmemoEnvelope.outgoing(original(),StandardExtensionElement.builder("encrypted","attacker:namespace").build());
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsGroupchatEnvelope() {
        Message group=original();group.setType(Message.Type.groupchat);
        OmemoEnvelope.outgoing(group,StandardExtensionElement.builder("encrypted",OmemoEnvelope.NAMESPACE).build());
    }
}
