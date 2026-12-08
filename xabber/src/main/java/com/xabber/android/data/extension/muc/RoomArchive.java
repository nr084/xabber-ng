package com.xabber.android.data.extension.muc;

import com.xabber.android.data.log.LogManager;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.mam.MamManager;
import org.jivesoftware.smackx.muc.MultiUserChat;
import org.jivesoftware.smackx.ping.packet.Ping;
import org.jxmpp.jid.FullJid;

import java.util.Date;
import java.util.HashSet;

final class RoomArchive {
    private static final int PAGE_SIZE = 50;

    private RoomArchive() {}

    interface Entry {
        void receive(Message message, Date timestamp, String archiveId);
    }

    /** Only explicit loss of membership permits a rejoin; a timeout alone does not. */
    static boolean selfPing(XMPPConnection connection, FullJid occupant) {
        try {
            connection.createStanzaCollectorAndSend(new Ping(occupant)).nextResultOrThrow(5000);
        } catch (XMPPException.XMPPErrorException error) {
            return error.getStanzaError() != null
                    && error.getStanzaError().getCondition() == StanzaError.Condition.not_acceptable;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (org.jivesoftware.smack.SmackException unavailable) {
            LogManager.d("RoomArchive", "Room self-ping unavailable");
        }
        return false;
    }

    static void fetch(MultiUserChat room, long since, Entry entry) {
        var manager = MamManager.getInstanceFor(room);
        try {
            if (!manager.isSupported()) return;
            var args = MamManager.MamQueryArgs.builder().setResultPageSize(PAGE_SIZE);
            if (since > 0) args.limitResultsSince(new Date(since));
            else args.queryLastPage();
            var query = manager.queryArchive(args.build());
            var seen = new HashSet<String>();
            while (true) {
                boolean progressed = false;
                for (var result : query.getMamResultExtensions()) {
                    String id = result.getId();
                    if (id == null || id.isEmpty() || !seen.add(id)) continue;
                    progressed = true;
                    var forwarded = result.getForwarded();
                    var message = forwarded.getForwardedStanza();
                    var delay = forwarded.getDelayInformation();
                    if (delay != null && message.getType() == Message.Type.groupchat
                            && message.getFrom() != null && room.getRoom().equals(message.getFrom().asBareJid())) {
                        entry.receive(message, delay.getStamp(), id);
                    }
                }
                if (!progressed || query.isComplete() || !room.isJoined()) return;
                query.pageNext(PAGE_SIZE);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Exception unavailable) {
            LogManager.d("RoomArchive", "Room archive unavailable: " + unavailable.getClass().getSimpleName());
        }
    }
}
