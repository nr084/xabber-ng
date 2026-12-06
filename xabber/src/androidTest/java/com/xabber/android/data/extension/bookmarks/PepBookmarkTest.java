package com.xabber.android.data.extension.bookmarks;

import com.xabber.xmpp.PrivatePepPublish;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class PepBookmarkTest {
    private static final String NODE = "urn:xmpp:bookmarks:1";

    @Test
    public void readsRoomAndAutojoinFromPepItem() {
        var payload = StandardExtensionElement.builder("conference", NODE)
                .addAttribute("name", "Test room").addAttribute("autojoin", "1")
                .addElement("nick", "tester").build();
        var bookmark = BookmarkRepository.parseConference(new PayloadItem<>("room@conference.example.org", payload));
        assertNotNull(bookmark);
        assertEquals("room@conference.example.org", bookmark.getJid().toString());
        assertEquals("Test room", bookmark.getName());
        assertEquals("tester", bookmark.getNickname().toString());
        assertTrue(bookmark.isAutoJoin());
        assertNull(BookmarkRepository.parseConference(new PayloadItem<>("room@conference.example.org/tester", payload)));
    }

    @Test
    public void requestsPrivatePersistentPublish() throws Exception {
        var owner = JidCreate.entityBareFrom("owner@example.org");
        var room = "room@conference.example.org";
        var payload = StandardExtensionElement.builder("conference", NODE).addAttribute("autojoin", "true").build();
        var request = PrivatePepPublish.request(owner, NODE, room, payload);
        assertEquals(owner, request.getTo());
        String xml = request.toXML().toString();
        assertTrue(xml.contains(NODE));
        assertTrue(xml.contains(room));
        assertTrue(xml.contains("pubsub#persist_items"));
        assertTrue(xml.contains("<value>whitelist</value>"));
    }
}
