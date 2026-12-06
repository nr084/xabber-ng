package com.xabber.android.data.extension.chat_markers;

import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.sid.element.StanzaIdElement;
import org.jxmpp.jid.BareJid;
import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import org.jivesoftware.smackx.pubsub.packet.PubSub;

/** XEP-0490 displayed state scoped to the user's archive or the room. */
public final class DisplayedSynchronization {
    public static final String NODE = "urn:xmpp:mds:displayed:0";
    private static final int MAX_PENDING = 512;
    private record ChatKey(com.xabber.android.data.entity.AccountJid account,
                           com.xabber.android.data.entity.UserJid peer) {}
    // Accessed only on the main thread.
    private static final java.util.LinkedHashMap<ChatKey, StandardExtensionElement> pending =
            new java.util.LinkedHashMap<>();

    private DisplayedSynchronization() {}

    public static void register(com.xabber.android.data.entity.AccountJid account,
                                org.jivesoftware.smack.XMPPConnection connection) {
        org.jivesoftware.smackx.disco.ServiceDiscoveryManager.getInstanceFor(connection)
                .addFeature(NODE + "+notify");
        org.jivesoftware.smackx.pep.PepManager.getInstanceFor(connection).addPepListener((from, event, stanza) -> {
            if (!account.getFullJid().asBareJid().equals(from)
                    || !(event.getEvent() instanceof org.jivesoftware.smackx.pubsub.ItemsExtension)) return;
            var items = (org.jivesoftware.smackx.pubsub.ItemsExtension) event.getEvent();
            if (!NODE.equals(items.getNode())) return;
            for (var element : items.getItems()) {
                if (element instanceof org.jivesoftware.smackx.pubsub.Item) {
                    receive(account, (org.jivesoftware.smackx.pubsub.Item) element);
                }
            }
        });
    }

    public static void restore(com.xabber.android.data.entity.AccountJid account,
                               org.jivesoftware.smack.XMPPConnection connection) {
        Application.getInstance().runInBackgroundUserRequest(() -> {
            try {
                var owner = account.getFullJid().asEntityBareJidIfPossible();
                if (owner == null || !connection.isAuthenticated()) return;
                var node = org.jivesoftware.smackx.pubsub.PubSubManager.getInstanceFor(connection, owner)
                        .getLeafNode(NODE);
                for (org.jivesoftware.smackx.pubsub.Item item : node.getItems()) {
                    receive(account, item);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception unavailable) {
                // The server may not yet have a displayed state node.
            }
        });
    }

    private static void receive(com.xabber.android.data.entity.AccountJid account,
                                org.jivesoftware.smackx.pubsub.Item item) {
        if (!(item instanceof org.jivesoftware.smackx.pubsub.PayloadItem<?>)) return;
        var payload = ((org.jivesoftware.smackx.pubsub.PayloadItem<?>) item).getPayload();
        if (payload == null || item.getId() == null || !NODE.equals(payload.getNamespace())) return;
        try {
            var peer = com.xabber.android.data.entity.UserJid.from(item.getId());
            if (!peer.getBareJid().toString().equals(item.getId())) return;
            var parser = org.jivesoftware.smack.util.PacketParserUtils.getParserFor(payload.toXML().toString());
            var mark = org.jivesoftware.smack.parsing.StandardExtensionElementProvider.INSTANCE
                    .parse(parser, parser.getDepth(), org.jivesoftware.smack.packet.XmlEnvironment.EMPTY);
            Application.getInstance().runOnUiThread(() -> {
                var key = new ChatKey(account, peer);
                pending.remove(key);
                pending.put(key, mark);
                if (pending.size() > MAX_PENDING) pending.remove(pending.keySet().iterator().next());
                retry(key);
            });
        } catch (Exception malformed) {
            // Ignore unrelated or malformed items.
        }
    }

    public static void onHistoryStored(com.xabber.android.data.entity.AccountJid account,
                                       com.xabber.android.data.entity.UserJid peer) {
        Application.getInstance().runOnUiThread(() -> retry(new ChatKey(account, peer)));
    }

    private static void retry(ChatKey key) {
        StandardExtensionElement mark = pending.get(key);
        if (mark == null) return;
        var account = key.account();
        var peer = key.peer();
        var chat = com.xabber.android.data.message.MessageManager.getInstance().getChat(account, peer);
        if (chat == null) return;
        boolean room = chat instanceof com.xabber.android.data.extension.muc.RoomChat;
        BareJid archive = room ? peer.getBareJid() : account.getFullJid().asBareJid();
        String id = read(mark, archive);
        if (id == null) {
            pending.remove(key);
            return;
        }
        var realm = com.xabber.android.data.database.MessageDatabaseManager.getInstance().getRealmUiThread();
        var messages = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, peer.toString());
        MessageItem reference = messages.equalTo(room ? MessageItem.Fields.STANZA_ID : MessageItem.Fields.ARCHIVED_ID, id)
                .findFirst();
        if (reference != null) {
            pending.remove(key);
            chat.markAsRead(reference, false);
        }
    }

    static void publish(MessageItem item) {
        if (!item.isIncoming() || item.getOriginalStanza() == null) return;
        var account = item.getAccount();
        BareJid own = account.getFullJid().asBareJid();
        BareJid chat = item.getUser().getBareJid();
        StandardExtensionElement mark;
        try {
            Message original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(item.getOriginalStanza());
            mark = payload(original, item.isFromMUC() ? chat : own);
        } catch (Exception malformed) {
            return;
        }
        if (mark == null) return;
        Application.getInstance().runInBackgroundUserRequest(() -> {
            var accountItem = AccountManager.getInstance().getAccount(account);
            var connection = accountItem == null ? null : accountItem.getConnection();
            if (connection == null || !connection.isAuthenticated()) return;
            connection.sendIqRequestAsync(publishRequest(own, chat, mark));
        });
    }

    static PubSub publishRequest(BareJid owner, BareJid chat, StandardExtensionElement mark) {
        return com.xabber.xmpp.PrivatePepPublish.request(owner, NODE, chat.toString(), mark);
    }

    public static StandardExtensionElement payload(Message message, BareJid archive) {
        String id = null;
        for (ExtensionElement extension : message.getExtensions(StanzaIdElement.ELEMENT, StanzaIdElement.NAMESPACE)) {
            if (!(extension instanceof StanzaIdElement)) continue;
            StanzaIdElement candidate = (StanzaIdElement) extension;
            if (!archive.toString().equals(candidate.getBy())) continue;
            if (id != null || candidate.getId() == null || candidate.getId().isEmpty()) return null;
            id = candidate.getId();
        }
        if (id == null) return null;
        return StandardExtensionElement.builder("displayed", NODE)
                .addElement(StandardExtensionElement.builder(StanzaIdElement.ELEMENT, StanzaIdElement.NAMESPACE)
                        .addAttribute("by", archive.toString()).addAttribute("id", id).build())
                .build();
    }

    public static String read(StandardExtensionElement payload, BareJid archive) {
        if (!"displayed".equals(payload.getElementName()) || !NODE.equals(payload.getNamespace())
                || payload.getElements().size() != 1) return null;
        StandardExtensionElement id = payload.getElements().get(0);
        if (!StanzaIdElement.ELEMENT.equals(id.getElementName()) || !StanzaIdElement.NAMESPACE.equals(id.getNamespace())
                || !archive.toString().equals(id.getAttributeValue("by"))) return null;
        String value = id.getAttributeValue("id");
        return value == null || value.isEmpty() ? null : value;
    }
}
