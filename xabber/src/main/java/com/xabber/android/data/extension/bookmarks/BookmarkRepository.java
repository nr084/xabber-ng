/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.bookmarks;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smackx.bookmarks.Bookmarks;
import org.jivesoftware.smackx.bookmarks.BookmarkedConference;
import org.jivesoftware.smackx.bookmarks.BookmarkedURL;
import org.jivesoftware.smackx.iqprivate.PrivateDataManager;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.parts.Resourcepart;
import java.util.ArrayList;
import java.util.List;

/** XEP-0048 compatibility storage. Every mutation reads the current server state. */
final class BookmarkRepository {
    private static final String PEP_BOOKMARKS = "urn:xmpp:bookmarks:1";
    private final XMPPConnection connection;
    private final PrivateDataManager privateData;
    private BookmarkRepository(XMPPConnection connection) {
        this.connection = connection;
        privateData = PrivateDataManager.getInstanceFor(connection);
        PrivateDataManager.addPrivateDataProvider(Bookmarks.ELEMENT, Bookmarks.NAMESPACE, new Bookmarks.Provider());
    }
    static BookmarkRepository getBookmarkManager(XMPPConnection connection) { return new BookmarkRepository(connection); }
    boolean isSupported() throws SmackException.NoResponseException, SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, InterruptedException { return compatiblePepOwner() != null || privateData.isSupported(); }
    private Bookmarks read() throws SmackException.NoResponseException, SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, InterruptedException {
        return (Bookmarks) privateData.getPrivateData(Bookmarks.ELEMENT, Bookmarks.NAMESPACE);
    }
    List<BookmarkedConference> getBookmarkedConferences() throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) {
            var owner = compatiblePepOwner();
            if (owner != null) {
                try {
                    var node = org.jivesoftware.smackx.pubsub.PubSubManager.getInstanceFor(connection, owner)
                            .getLeafNode(PEP_BOOKMARKS);
                    List<BookmarkedConference> result = new ArrayList<>();
                    for (org.jivesoftware.smackx.pubsub.Item item : node.getItems()) {
                        BookmarkedConference conference = parseConference(item);
                        if (conference != null) result.add(conference);
                    }
                    return result;
                } catch (org.jivesoftware.smackx.pubsub.PubSubException.NotALeafNodeException
                         | org.jivesoftware.smackx.pubsub.PubSubException.NotAPubSubNodeException unavailable) {
                    // Private XML remains available on servers with compatibility support.
                } catch (XMPPException.XMPPErrorException error) {
                    if (error.getStanzaError().getCondition()
                            != org.jivesoftware.smack.packet.StanzaError.Condition.item_not_found) throw error;
                }
            }
            return new ArrayList<>(read().getBookmarkedConferences());
        }
    }

    private EntityBareJid compatiblePepOwner() throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        var bound = connection.getUser();
        if (bound == null) return null;
        var owner = bound.asEntityBareJidIfPossible();
        return owner != null && org.jivesoftware.smackx.disco.ServiceDiscoveryManager.getInstanceFor(connection)
                .supportsFeature(owner, PEP_BOOKMARKS + "#compat") ? owner : null;
    }

    static BookmarkedConference parseConference(org.jivesoftware.smackx.pubsub.Item item) {
        if (!(item instanceof org.jivesoftware.smackx.pubsub.PayloadItem<?>) || item.getId() == null) return null;
        var payload = ((org.jivesoftware.smackx.pubsub.PayloadItem<?>) item).getPayload();
        if (payload == null || !"conference".equals(payload.getElementName())
                || !PEP_BOOKMARKS.equals(payload.getNamespace())) return null;
        try {
            EntityBareJid room = org.jxmpp.jid.impl.JidCreate.entityBareFrom(item.getId());
            if (!room.toString().equals(item.getId())) return null;
            var parser = org.jivesoftware.smack.util.PacketParserUtils.getParserFor(payload.toXML().toString());
            var conference = org.jivesoftware.smack.parsing.StandardExtensionElementProvider.INSTANCE
                    .parse(parser, parser.getDepth(), org.jivesoftware.smack.packet.XmlEnvironment.EMPTY);
            String nick = childText(conference, "nick");
            String autojoin = conference.getAttributeValue("autojoin");
            return new Conference(conference.getAttributeValue("name"), room,
                    "true".equals(autojoin) || "1".equals(autojoin),
                    nick == null || nick.isEmpty() ? null : Resourcepart.from(nick),
                    childText(conference, "password"));
        } catch (Exception malformed) {
            return null;
        }
    }

    private static String childText(org.jivesoftware.smack.packet.StandardExtensionElement element, String name) {
        var child = element.getFirstElement(name, PEP_BOOKMARKS);
        return child == null ? null : child.getText();
    }
    List<BookmarkedURL> getBookmarkedURLs() throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) { return new ArrayList<>(read().getBookmarkedURLS()); }
    }
    void addBookmarkedConference(String name, EntityBareJid jid, boolean autoJoin, Resourcepart nick, String password)
            throws SmackException.NoResponseException, SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) {
            var owner = compatiblePepOwner();
            if (owner != null) {
                var existing = readPepConference(owner, jid);
                var payload = org.jivesoftware.smack.packet.StandardExtensionElement.builder("conference", PEP_BOOKMARKS)
                        .addAttribute("autojoin", Boolean.toString(autoJoin));
                if (name != null) payload.addAttribute("name", name);
                if (nick != null) payload.addElement("nick", nick.toString());
                if (password != null && !password.isEmpty()) payload.addElement("password", password);
                if (existing != null) {
                    for (var child : existing.getElements()) {
                        boolean replaced = PEP_BOOKMARKS.equals(child.getNamespace())
                                && ("nick".equals(child.getElementName()) || "password".equals(child.getElementName()));
                        if (!replaced) payload.addElement(child);
                    }
                }
                var request = com.xabber.xmpp.PrivatePepPublish.request(owner, PEP_BOOKMARKS, jid.toString(), payload.build());
                connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
                return;
            }
            Bookmarks value = read();
            value.getBookmarkedConferences().removeIf(item -> !item.isShared() && item.getJid().equals(jid));
            value.addBookmarkedConference(new Conference(name, jid, autoJoin, nick, password));
            privateData.setPrivateData(value);
        }
    }

    private org.jivesoftware.smack.packet.StandardExtensionElement readPepConference(EntityBareJid owner, EntityBareJid room)
            throws SmackException.NoResponseException, SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, InterruptedException {
        try {
            var node = org.jivesoftware.smackx.pubsub.PubSubManager.getInstanceFor(connection, owner)
                    .getLeafNode(PEP_BOOKMARKS);
            List<org.jivesoftware.smackx.pubsub.Item> items = node.getItems(java.util.Collections.singletonList(room.toString()));
            if (items.isEmpty()) return null;
            if (items.size() != 1 || !(items.get(0) instanceof org.jivesoftware.smackx.pubsub.PayloadItem<?>)
                    || !room.toString().equals(items.get(0).getId())) {
                throw new IllegalStateException("Unexpected existing bookmark");
            }
            var payload = ((org.jivesoftware.smackx.pubsub.PayloadItem<?>) items.get(0)).getPayload();
            if (payload == null || !PEP_BOOKMARKS.equals(payload.getNamespace())
                    || !"conference".equals(payload.getElementName())) throw new IllegalStateException("Invalid bookmark payload");
            var parser = org.jivesoftware.smack.util.PacketParserUtils.getParserFor(payload.toXML().toString());
            return org.jivesoftware.smack.parsing.StandardExtensionElementProvider.INSTANCE
                    .parse(parser, parser.getDepth(), org.jivesoftware.smack.packet.XmlEnvironment.EMPTY);
        } catch (org.jivesoftware.smackx.pubsub.PubSubException.NotALeafNodeException
                 | org.jivesoftware.smackx.pubsub.PubSubException.NotAPubSubNodeException unavailable) {
            return null;
        } catch (XMPPException.XMPPErrorException error) {
            if (error.getStanzaError().getCondition()
                    == org.jivesoftware.smack.packet.StanzaError.Condition.item_not_found) return null;
            throw error;
        } catch (java.io.IOException | org.jivesoftware.smack.xml.XmlPullParserException malformed) {
            throw new IllegalStateException("Cannot preserve existing bookmark payload", malformed);
        }
    }
    void removeBookmarkedConference(EntityBareJid jid) throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) {
            var owner = compatiblePepOwner();
            if (owner != null) {
                var namespace = org.jivesoftware.smackx.pubsub.packet.PubSubNamespace.basic;
                var request = new org.jivesoftware.smackx.pubsub.packet.PubSub(owner,
                        org.jivesoftware.smack.packet.IQ.Type.set, namespace);
                String xmlns = namespace.getXmlns();
                request.addExtension(org.jivesoftware.smack.packet.StandardExtensionElement.builder("retract", xmlns)
                        .addAttribute("node", PEP_BOOKMARKS).addAttribute("notify", "true")
                        .addElement(org.jivesoftware.smack.packet.StandardExtensionElement.builder("item", xmlns)
                                .addAttribute("id", jid.toString()).build()).build());
                try {
                    connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
                    return;
                } catch (XMPPException.XMPPErrorException error) {
                    if (error.getStanzaError().getCondition()
                            != org.jivesoftware.smack.packet.StanzaError.Condition.item_not_found) throw error;
                }
            }
            Bookmarks value = read();
            if (value.getBookmarkedConferences().removeIf(item -> !item.isShared() && item.getJid().equals(jid))) privateData.setPrivateData(value);
        }
    }
    void addBookmarkedURL(String url, String name, boolean rss) throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) {
            Bookmarks value = read();
            value.getBookmarkedURLS().removeIf(item -> !item.isShared() && item.getURL().equals(url));
            value.addBookmarkedURL(new Url(url, name, rss));
            privateData.setPrivateData(value);
        }
    }
    void removeBookmarkedURL(String url) throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) {
            Bookmarks value = read();
            if (value.getBookmarkedURLS().removeIf(item -> !item.isShared() && item.getURL().equals(url))) privateData.setPrivateData(value);
        }
    }
    private static final class Conference extends BookmarkedConference {
        Conference(String name, EntityBareJid jid, boolean autoJoin, Resourcepart nick, String password) { super(name,jid,autoJoin,nick,password); }
    }
    private static final class Url extends BookmarkedURL {
        Url(String url, String name, boolean rss) { super(url,name,rss); }
    }
}
