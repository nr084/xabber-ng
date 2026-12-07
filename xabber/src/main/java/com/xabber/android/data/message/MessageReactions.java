package com.xabber.android.data.message;

import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import io.realm.RealmResults;
import java.util.LinkedHashSet;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class MessageReactions {
    public static final String NAMESPACE = "urn:xmpp:reactions:0";

    private MessageReactions() {}

    public static String targetId(MessageItem item, boolean room) {
        Message original = originalMessage(item);
        if (room) {
            return original == null ? null : com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(original);
        }
        if (original != null) {
            String origin = com.xabber.xmpp.sid.UniqStanzaHelper.getOriginId(original);
            if (origin != null && !origin.isEmpty()) return origin;
            if (original.getStanzaId() != null && !original.getStanzaId().isEmpty()) return original.getStanzaId();
        }
        String packetId = item.getPacketId();
        return packetId == null || packetId.isEmpty() ? null : packetId;
    }

    public static boolean allowsStorage(MessageItem item) {
        Message original = originalMessage(item);
        return original != null && !original.hasExtension("no-store", "urn:xmpp:hints");
    }

    private static Message originalMessage(MessageItem item) {
        if (item.getOriginalStanza() == null) return null;
        try {
            return org.jivesoftware.smack.util.PacketParserUtils.parseStanza(item.getOriginalStanza());
        } catch (Exception unreadable) {
            return null;
        }
    }

    public static Message create(org.jxmpp.jid.Jid recipient, Message.Type type, String targetId,
                                 java.util.Set<String> values) {
        return create(recipient, type, targetId, values, true);
    }

    public static Message create(org.jxmpp.jid.Jid recipient, Message.Type type, String targetId,
                                 java.util.Set<String> values, boolean allowStorage) {
        if (targetId == null || targetId.isEmpty()) throw new IllegalArgumentException("Missing reaction target");
        Message message = new Message();
        message.setTo(recipient);
        message.setType(type);
        StandardExtensionElement.Builder reactions = StandardExtensionElement.builder("reactions", NAMESPACE)
                .addAttribute("id", targetId);
        for (String value : values) reactions.addElement("reaction", value);
        message.addExtension(reactions.build());
        if (allowStorage) message.addExtension(org.jivesoftware.smackx.hints.element.StoreHint.INSTANCE);
        else message.addExtension(org.jivesoftware.smackx.hints.element.NoStoreHint.INSTANCE);
        return message;
    }

    public static LinkedHashSet<String> selectedBy(String stored, String author) {
        LinkedHashSet<String> selected = new LinkedHashSet<>();
        if (stored == null) return selected;
        try {
            JSONArray values = new JSONObject(stored).optJSONArray(author);
            if (values != null) {
                for (int i = 0; i < values.length(); i++) selected.add(values.getString(i));
            }
        } catch (JSONException ignored) { selected.clear(); }
        return selected;
    }

    public static String describe(String stored) {
        if (stored == null) return "";
        try {
            JSONObject authors = new JSONObject(stored);
            StringBuilder text = new StringBuilder();
            java.util.Iterator<String> names = authors.keys();
            while (names.hasNext()) {
                String author = names.next();
                JSONArray values = authors.getJSONArray(author);
                if (text.length() > 0) text.append('\n');
                for (int i = 0; i < values.length(); i++) text.append(values.getString(i)).append(' ');
                text.append(author);
            }
            return text.toString();
        } catch (JSONException ignored) { return ""; }
    }

    public static boolean receive(AccountJid account, UserJid chat, Message message, boolean room) {
        ExtensionElement extension = message.getExtension("reactions", NAMESPACE);
        if (!(extension instanceof StandardExtensionElement)) return false;
        StandardExtensionElement reactions = (StandardExtensionElement) extension;
        String id = reactions.getAttributeValue("id");
        if (id == null || id.isEmpty() || message.getFrom() == null) return true;
        if (!message.getFrom().asBareJid().equals(chat.getBareJid())
                || (room && !message.getFrom().hasResource())) return true;
        String author = room ? message.getFrom().toString() : message.getFrom().asBareJid().toString();
        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (StandardExtensionElement reaction : reactions.getElements()) {
            if (!"reaction".equals(reaction.getElementName()) || !NAMESPACE.equals(reaction.getNamespace())) continue;
            String value = reaction.getText();
            if (value != null && !value.trim().isEmpty()) values.add(value);
        }
        store(account, chat, id, author, values, room);
        return true;
    }

    public static void store(AccountJid account, UserJid chat, String id, String author,
                             LinkedHashSet<String> values, boolean room) {
        MessageDatabaseManager.getInstance().getRealmUiThread().executeTransactionAsync(realm -> {
            RealmResults<MessageItem> candidates = realm.where(MessageItem.class)
                    .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                    .equalTo(MessageItem.Fields.USER, chat.toString())
                    .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                    .beginGroup().equalTo(MessageItem.Fields.STANZA_ID, id)
                    .or().equalTo(MessageItem.Fields.PACKET_ID, id)
                    .or().contains(MessageItem.Fields.ORIGINAL_STANZA, android.text.TextUtils.htmlEncode(id))
                    .endGroup().findAll();
            MessageItem target = null;
            for (MessageItem candidate : candidates) {
                if (!id.equals(targetId(candidate, room))) continue;
                if (target != null) return;
                target = candidate;
            }
            if (target == null) return;
            try {
                JSONObject authors = target.getReactions() == null ? new JSONObject() : new JSONObject(target.getReactions());
                if (values.isEmpty()) authors.remove(author);
                else authors.put(author, new JSONArray(values));
                target.setReactions(authors.length() == 0 ? null : authors.toString());
            } catch (JSONException ignored) { /* Preserve existing data if it cannot be decoded. */ }
        });
    }
}
