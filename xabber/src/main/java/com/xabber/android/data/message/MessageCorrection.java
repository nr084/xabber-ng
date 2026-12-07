package com.xabber.android.data.message;

import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;

import io.realm.Realm;

import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.message_correct.element.MessageCorrectExtension;

/** XEP-0308 replacement references and sender validation. */
public final class MessageCorrection {
    public static final String NAMESPACE = "urn:xmpp:message-correct:0";
    private static final String ELEMENT = "replace";

    private MessageCorrection() {}

    public static ExtensionElement replace(String originalId) {
        if (originalId == null || originalId.isEmpty()) throw new IllegalArgumentException("Missing original ID");
        return StandardExtensionElement.builder(ELEMENT, NAMESPACE).addAttribute("id", originalId).build();
    }

    public static String originalId(Message correction) {
        if (correction.hasExtension("retract", MessageRetraction.RETRACT)) return null;
        var extensions = correction.getExtensions(ELEMENT, NAMESPACE);
        if (extensions.size() != 1) return null;
        ExtensionElement extension = extensions.get(0);
        String id;
        if (extension instanceof MessageCorrectExtension) {
            id = ((MessageCorrectExtension) extension).getIdInitialMessage();
        } else if (extension instanceof StandardExtensionElement) {
            id = ((StandardExtensionElement) extension).getAttributeValue("id");
        } else {
            return null;
        }
        return id == null || id.isEmpty() ? null : id;
    }

    public static Message build(Message original, String newText) {
        if (original.getTo() == null || original.getType() != Message.Type.chat
                || original.getBody() == null || newText == null || newText.trim().isEmpty()
                || originalId(original) != null) {
            throw new IllegalArgumentException("Expected an original private chat message and replacement text");
        }
        Message correction = new Message(original.getTo());
        correction.setType(original.getType());
        correction.setStanzaId(java.util.UUID.randomUUID().toString());
        if (original.getThread() != null) correction.setThread(original.getThread());
        correction.setBody(newText);
        correction.addExtension(replace(original.getStanzaId()));
        for (ExtensionElement extension : original.getExtensions()) {
            // These payloads still describe the message after replacing plain text.
            if (extension instanceof org.jivesoftware.smackx.receipts.DeliveryReceiptRequest
                    || extension instanceof com.xabber.android.data.extension.chat_markers.ChatMarkersElements.MarkableExtension
                    || ("reply".equals(extension.getElementName())
                        && MessageManager.REPLY_NAMESPACE.equals(extension.getNamespace()))) {
                correction.addExtension(extension);
            }
        }
        return correction;
    }

    public static boolean matchesOriginal(Message correction, Message original) {
        String id = originalId(correction);
        return id != null && id.equals(original.getStanzaId()) && correction.getFrom() != null
                && original.getFrom() != null && correction.getFrom().isEntityJid() && original.getFrom().isEntityJid()
                && correction.getFrom().asBareJid().equals(original.getFrom().asBareJid())
                && correction.getType() == original.getType();
    }

    static boolean applyToSavedIncoming(Realm realm, AccountJid account, UserJid peer, Message correction,
                                        String text, String markup, long editedAt) {
        String id = originalId(correction);
        if (id == null || correction.getFrom() == null) return false;
        MessageItem target = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, peer.toString())
                .equalTo(MessageItem.Fields.INCOMING, true)
                .equalTo(MessageItem.Fields.PACKET_ID, id)
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .sort(MessageItem.Fields.TIMESTAMP, io.realm.Sort.DESCENDING)
                .findFirst();
        if (target == null || target.isEncrypted() || target.isRetracted() || target.haveAttachments()
                || target.haveForwardedMessages() || target.getOriginalStanza() == null) return false;
        Message original;
        try {
            original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(target.getOriginalStanza());
        } catch (Exception malformed) {
            return false;
        }
        if (!matchesOriginal(correction, original)) return false;
        if (target.getEditedAt() >= editedAt) return true;
        boolean newerFromOriginalResource = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, peer.toString())
                .equalTo(MessageItem.Fields.INCOMING, true)
                .equalTo(MessageItem.Fields.ORIGINAL_FROM, original.getFrom().toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .greaterThan(MessageItem.Fields.TIMESTAMP, target.getTimestamp())
                .findFirst() != null;
        if (newerFromOriginalResource) return false;
        target.setText(text);
        target.setMarkupText(markup);
        target.setEdited(true);
        target.setEditedAt(editedAt);
        return true;
    }
}
