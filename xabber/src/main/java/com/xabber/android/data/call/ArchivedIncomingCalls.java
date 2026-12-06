package com.xabber.android.data.call;

import com.xabber.android.data.Application;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.service.UnifiedPushService;
import com.xabber.android.service.XmppPushRegistration;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.roster.Roster;
import org.jivesoftware.smackx.forward.packet.Forwarded;
import org.jivesoftware.smackx.mam.MamManager;
import org.jxmpp.jid.Jid;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

public final class ArchivedIncomingCalls {
    private static final int PAGE_SIZE = 100;
    private static final List<String> ENDS = List.of("retract", "finish", "reject", "proceed");

    private ArchivedIncomingCalls() {}

    public static void restoreAfterPush(AccountJid account, XMPPConnection connection) {
        Application application = Application.getInstance();
        if (!UnifiedPushService.wasRecentlyWoken() || !XmppPushRegistration.hasRoute(application, account.toString())) {
            return;
        }
        application.runInBackgroundUserRequest(() -> restore(application, account, connection));
    }

    private static void restore(Application context, AccountJid account, XMPPConnection connection) {
        try {
            MamManager manager = MamManager.getInstanceFor(connection);
            if (!manager.isSupported()) return;
            Date cutoff = new Date(System.currentTimeMillis() - JingleInvitation.RING_TIMEOUT_MS);
            MamManager.MamQuery query = manager.queryArchive(MamManager.MamQueryArgs.builder()
                    .limitResultsSince(cutoff).setResultPageSize(PAGE_SIZE).build());
            var archive = new ArrayList<>(query.getPage().getForwarded());
            while (!query.isComplete()) {
                if (!UnifiedPushService.wasRecentlyWoken() || query.pageNext(PAGE_SIZE).isEmpty()) return;
                archive.addAll(query.getPage().getForwarded());
            }
            var calls = activeCalls(account.getFullJid(), archive);
            boolean allowUnknown = SettingsManager.spamFilterMode() == SettingsManager.SpamFilterMode.disabled;
            Roster roster = Roster.getInstanceFor(connection);
            if (!allowUnknown && !roster.isLoaded()) roster.reloadAndWait();
            for (Forwarded<Message> record : calls) {
                Message message = record.getForwardedStanza();
                if (allowUnknown || roster.getEntry(message.getFrom().asBareJid()) != null) {
                    IncomingCallNotification.handleArchived(context, account, message, record.getDelayInformation().getStamp());
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (SmackException | XMPPException ignored) {
            // The live stanza path is still available when archive recovery fails.
        }
    }

    static List<Forwarded<Message>> activeCalls(Jid account, List<Forwarded<Message>> records) {
        var proposals = new LinkedHashMap<CallKey, Forwarded<Message>>();
        var ended = new HashSet<CallKey>();
        Jid self = account.asBareJid();
        for (Forwarded<Message> record : records) {
            Message message = record.getForwardedStanza();
            Jid from = message.getFrom();
            Jid to = message.getTo();
            if (from == null || to == null || record.getDelayInformation() == null) continue;
            boolean incoming = to.asBareJid().equals(self) && !from.asBareJid().equals(self);
            boolean outgoing = from.asBareJid().equals(self) && !to.asBareJid().equals(self);
            if (!incoming && !outgoing) continue;
            JingleInvitation.Incoming proposal = incoming ? JingleInvitation.incoming(message) : null;
            if (proposal != null) {
                proposals.putIfAbsent(new CallKey(from.asBareJid(), proposal.sessionId), record);
                continue;
            }
            for (String action : ENDS) {
                if (message.getExtension(action, JingleInvitation.NAMESPACE) instanceof StandardExtensionElement end) {
                    String session = end.getAttributeValue("id");
                    if (session != null) ended.add(new CallKey(incoming ? from.asBareJid() : to.asBareJid(), session));
                }
            }
        }
        proposals.keySet().removeAll(ended);
        return new ArrayList<>(proposals.values());
    }

    private record CallKey(Jid peer, String sessionId) {}
}
