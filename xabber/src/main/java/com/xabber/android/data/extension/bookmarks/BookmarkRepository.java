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
    private final XMPPConnection connection;
    private final PrivateDataManager privateData;
    private BookmarkRepository(XMPPConnection connection) {
        this.connection = connection;
        privateData = PrivateDataManager.getInstanceFor(connection);
        PrivateDataManager.addPrivateDataProvider(Bookmarks.ELEMENT, Bookmarks.NAMESPACE, new Bookmarks.Provider());
    }
    static BookmarkRepository getBookmarkManager(XMPPConnection connection) { return new BookmarkRepository(connection); }
    boolean isSupported() throws SmackException.NoResponseException, SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, InterruptedException { return privateData.isSupported(); }
    private Bookmarks read() throws SmackException.NoResponseException, SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, InterruptedException {
        return (Bookmarks) privateData.getPrivateData(Bookmarks.ELEMENT, Bookmarks.NAMESPACE);
    }
    List<BookmarkedConference> getBookmarkedConferences() throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) { return new ArrayList<>(read().getBookmarkedConferences()); }
    }
    List<BookmarkedURL> getBookmarkedURLs() throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) { return new ArrayList<>(read().getBookmarkedURLS()); }
    }
    void addBookmarkedConference(String name, EntityBareJid jid, boolean autoJoin, Resourcepart nick, String password)
            throws SmackException.NoResponseException, SmackException.NotConnectedException,
            XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) {
            Bookmarks value = read();
            value.getBookmarkedConferences().removeIf(item -> !item.isShared() && item.getJid().equals(jid));
            value.addBookmarkedConference(new Conference(name, jid, autoJoin, nick, password));
            privateData.setPrivateData(value);
        }
    }
    void removeBookmarkedConference(EntityBareJid jid) throws SmackException.NoResponseException,
            SmackException.NotConnectedException, XMPPException.XMPPErrorException, InterruptedException {
        synchronized (connection) {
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
