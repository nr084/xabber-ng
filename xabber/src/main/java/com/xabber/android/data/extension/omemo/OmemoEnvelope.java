/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smackx.delay.packet.DelayInformation;
import org.jivesoftware.smackx.eme.element.ExplicitMessageEncryptionElement;
import org.jivesoftware.smackx.hints.element.StoreHint;
import org.jivesoftware.smackx.sid.element.OriginIdElement;

/** A small, testable boundary between encrypted payload and unauthenticated XML. */
public final class OmemoEnvelope {
    public static final String NAMESPACE="eu.siacs.conversations.axolotl";
    static final String OMEMO2_NAMESPACE = "urn:xmpp:omemo:2";
    private static final String ENCRYPTED = "encrypted";
    private OmemoEnvelope() { }

    static boolean containsEncrypted(Stanza stanza) {
        return stanza.hasExtension(ENCRYPTED, NAMESPACE) || containsOmemo2(stanza) || containsMonocles(stanza);
    }

    static boolean containsMonocles(Stanza stanza) {
        return stanza.hasExtension(ENCRYPTED, MonoclesPqDeviceList.NAMESPACE);
    }

    static boolean containsOmemo2(Stanza stanza) {
        return stanza.hasExtension(ENCRYPTED, OMEMO2_NAMESPACE);
    }

    public static boolean requiresEncryption(boolean queuedRequired,boolean currentRequired) {
        return queuedRequired || currentRequired;
    }

    public static Message outgoing(Message source,ExtensionElement encryptedPayload) {
        if(source.getTo()==null || !source.getTo().isEntityJid() || source.getType()!=Message.Type.chat
                || source.getStanzaId()==null || source.getStanzaId().isEmpty()) throw new IllegalArgumentException("OMEMO requires an addressed one-to-one message with an id");
        String namespace = encryptedPayload.getNamespace();
        if (!ENCRYPTED.equals(encryptedPayload.getElementName())
                || !(NAMESPACE.equals(namespace) || OMEMO2_NAMESPACE.equals(namespace)
                || MonoclesPqDeviceList.NAMESPACE.equals(namespace))) {
            throw new IllegalArgumentException("Unexpected encrypted payload");
        }
        Message result=new Message();
        result.setStanzaId(source.getStanzaId());result.setTo(source.getTo().asBareJid());result.setType(Message.Type.chat);
        result.setBody("This message is encrypted with OMEMO.");
        result.addExtension(encryptedPayload);
        result.addExtension(new ExplicitMessageEncryptionElement(namespace,"OMEMO"));
        result.addExtension(StoreHint.INSTANCE);
        result.addExtension(new OriginIdElement(source.getStanzaId()));
        // Body, subject, thread, XHTML, attachment URLs and references are not copied.
        return result;
    }

    public static Message incoming(Message source,String authenticatedBody) {
        Message result=new Message();
        result.setFrom(source.getFrom());result.setTo(source.getTo());result.setType(source.getType());result.setStanzaId(source.getStanzaId());
        result.setBody(authenticatedBody);
        OriginIdElement origin=source.getExtension(OriginIdElement.class);if(origin!=null)result.addExtension(origin);
        DelayInformation delay=DelayInformation.from(source);if(delay!=null)result.addExtension(delay);
        return result;
    }
}
