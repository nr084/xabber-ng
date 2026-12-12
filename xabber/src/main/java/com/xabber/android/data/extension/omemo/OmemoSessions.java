/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import android.util.Base64;
import com.xabber.android.data.Application;
import com.xabber.android.data.connection.ConnectionItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.httpfileupload.EncryptedFileSource;
import com.xabber.android.data.message.AbstractChat;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.data.security.StorageSecurityException;
import com.xabber.xmpp.security.MessageTrust;
import org.jivesoftware.smack.AbstractConnectionListener;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.carbons.packet.CarbonExtension;
import org.jivesoftware.smackx.delay.packet.DelayInformation;
import org.jivesoftware.smackx.eme.element.ExplicitMessageEncryptionElement;
import org.jivesoftware.smackx.hints.element.StoreHint;
import com.xabber.android.data.extension.otr.OTRManager;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.extension.muc.MUCManager;
import org.jivesoftware.smackx.omemo.OmemoConfiguration;
import org.jivesoftware.smackx.omemo.OmemoManager;
import org.jivesoftware.smackx.omemo.OmemoMessage;
import org.jivesoftware.smackx.omemo.OmemoService;
import org.jivesoftware.smackx.omemo.element.OmemoElement;
import org.jivesoftware.smackx.omemo.element.OmemoElement_VAxolotl;
import org.jivesoftware.smackx.omemo.internal.OmemoDevice;
import org.jivesoftware.smackx.omemo.listener.OmemoMessageListener;
import org.jivesoftware.smackx.omemo.signal.SignalOmemoService;
import org.jivesoftware.smackx.omemo.trust.OmemoFingerprint;
import org.jivesoftware.smackx.omemo.trust.OmemoTrustCallback;
import org.jivesoftware.smackx.omemo.trust.TrustState;
import org.jivesoftware.smackx.sid.element.OriginIdElement;
import org.jxmpp.jid.BareJid;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * OMEMO 2 and legacy OMEMO sessions with explicit device trust.
 * Disk/network methods run on connection or background workers. Required messages
 * are never returned as cleartext if initialization, trust or encryption fails.
 */
public final class OmemoSessions implements com.xabber.android.data.OnWipeListener, com.xabber.android.data.account.listeners.OnAccountRemovedListener {
    private static final OmemoSessions INSTANCE = new OmemoSessions();
    private static final String NAMESPACE = OmemoElement_VAxolotl.NAMESPACE;
    private final Map<XMPPConnection, Session> connections = new WeakHashMap<>();
    private final Map<String, Session> accounts = new HashMap<>();
    private final Map<String, ChatRequirement> required = new HashMap<>();
    private final java.util.Set<String> pendingRequired = new java.util.HashSet<>();
    private record Decrypted(boolean trusted, com.xabber.android.data.message.MessageEncryption protocol) {}
    private static final Map<Message, Decrypted> decrypted = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Message, StandardExtensionElement> protectedFileSharing =
            Collections.synchronizedMap(new WeakHashMap<>());
    private EncryptedOmemoStore store;
    private boolean serviceReady;
    private volatile boolean terminal;

    public enum ChatRequirement {
        DEFAULT(-1), OFF(0), AUTOMATIC(1), OMEMO(2), OMEMO_2(3), MONOCLES_PQ(4);

        private final byte storedValue;

        ChatRequirement(int storedValue) {
            this.storedValue = (byte) storedValue;
        }
    }

    private OmemoSessions() { }
    public static OmemoSessions getInstance() { return INSTANCE; }
    private static String encode(String value) {
        return Base64.encodeToString(value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.NO_PADDING | Base64.URL_SAFE);
    }
    private static String accountKey(AccountJid account) { return account.getFullJid().asBareJid().toString(); }
    private static String setting(AccountJid account, UserJid user) {
        return "settings/" + encode(accountKey(account)) + "/required/" + encode(user.getBareJid().toString());
    }
    private synchronized EncryptedOmemoStore store() {
        if (terminal) throw new StorageSecurityException("OMEMO storage is closed after a full wipe");
        if (store == null) store = new EncryptedOmemoStore(Application.getInstance());
        return store;
    }
    /** Persistent policy is read even when the account is offline after a restart. */
    public boolean isRequired(AccountJid account, UserJid user) {
        if (terminal || Application.getInstance().isClosing()) return true;
        var policy = SettingsManager.requiredChatEncryption(account);
        if (policy != SettingsManager.RequiredChatEncryption.chat && !MUCManager.getInstance().hasRoom(account, user)) {
            return policy.requiresOmemo();
        }
        var requirement = chatRequirement(account, user);
        return requirement != ChatRequirement.OFF && requirement != ChatRequirement.DEFAULT;
    }

    public synchronized ChatRequirement chatRequirement(AccountJid account, UserJid user) {
        String key = setting(account, user);
        if (required.containsKey(key)) return required.get(key);
        try {
            byte[] value = store().read(key);
            if (value != null && value.length != 1) throw new IOException("Invalid encryption policy");
            ChatRequirement result = value == null ? ChatRequirement.DEFAULT : switch (value[0]) {
                case 0 -> ChatRequirement.OFF;
                case 1 -> ChatRequirement.AUTOMATIC;
                case 2 -> ChatRequirement.OMEMO;
                case 3 -> ChatRequirement.OMEMO_2;
                case 4 -> ChatRequirement.MONOCLES_PQ;
                default -> throw new IOException("Invalid encryption policy");
            };
            required.put(key,result);
            return result;
        } catch (IOException | StorageSecurityException e) {
            // Corrupt local policy cannot authorize a plaintext downgrade.
            return ChatRequirement.AUTOMATIC;
        }
    }

    public SettingsManager.RequiredChatEncryption outgoingProtocol(AccountJid account, UserJid user) {
        var accountPolicy = SettingsManager.requiredChatEncryption(account);
        if (accountPolicy != SettingsManager.RequiredChatEncryption.chat) return accountPolicy;
        return switch (chatRequirement(account, user)) {
            case OMEMO -> SettingsManager.RequiredChatEncryption.omemo;
            case OMEMO_2 -> SettingsManager.RequiredChatEncryption.omemo2;
            case MONOCLES_PQ -> SettingsManager.RequiredChatEncryption.monocles_pq;
            default -> accountPolicy;
        };
    }

    public void setRequired(AccountJid account, UserJid user, ChatRequirement requirement) throws IOException {
        if (requirement == ChatRequirement.MONOCLES_PQ) {
            throw new IOException("Monocles PQ requires verification of the contact's devices");
        }
        saveRequirement(account, user, requirement);
    }

    public record MonoclesFingerprint(int device, String fingerprint) {}

    public List<MonoclesFingerprint> monoclesFingerprints(AccountJid account, UserJid user) throws Exception {
        return monoclesDevices(account, user).stream().map(OmemoSessions::monoclesFingerprint).toList();
    }

    public MonoclesFingerprint localMonoclesFingerprint(AccountJid account) throws Exception {
        var own = org.jxmpp.jid.impl.JidCreate.entityBareFrom(accountKey(account));
        var local = MonoclesPqLocalKeys.loadOrCreate(store(), own, new java.security.SecureRandom());
        return new MonoclesFingerprint(local.device(), fingerprintHex(MonoclesPqBundleTranscript.hybridFingerprint(
                local.identity().publicKey(), local.pqIdentity().getPublicKey())));
    }

    public void publishLocalMonoclesDevice(AccountJid account) throws Exception {
        var session = session(account);
        var connection = session.connection;
        var own = connection.getUser().asEntityBareJid();
        var local = MonoclesPqLocalKeys.loadOrCreate(store(), own, new java.security.SecureRandom());
        session.publishPq(local, true);
    }

    private static MonoclesFingerprint monoclesFingerprint(MonoclesPqDirectory.Device device) {
        return new MonoclesFingerprint(device.id(), fingerprintHex(MonoclesPqBundleTranscript.hybridFingerprint(
                device.identity().classical(), device.identity().postQuantum())));
    }

    private List<MonoclesPqDirectory.Device> monoclesDevices(AccountJid account, UserJid user) throws Exception {
        if (MUCManager.getInstance().hasRoom(account, user)) {
            throw new IOException("Monocles PQ requires a personal chat");
        }
        var session = session(account);
        var connection = session.connection;
        var own = connection.getUser().asEntityBareJid();
        var peer = user.getJid().asEntityBareJidIfPossible();
        if (peer == null || own.equals(peer)) throw new IOException("Invalid Monocles PQ contact");
        return MonoclesPqDirectory.fetch(connection, peer);
    }

    public void enableMonoclesPq(AccountJid account, UserJid user, List<MonoclesFingerprint> displayed) throws Exception {
        enableMonoclesPq(account, user, List.copyOf(displayed), true);
    }

    public boolean enableVerifiedMonoclesPq(AccountJid account, UserJid user) throws Exception {
        return enableMonoclesPq(account, user, List.of(), false);
    }

    private boolean enableMonoclesPq(AccountJid account, UserJid user, List<MonoclesFingerprint> displayed,
                                    boolean confirmingFingerprints) throws Exception {
        var policy = SettingsManager.requiredChatEncryption(account);
        if (policy != SettingsManager.RequiredChatEncryption.chat
                && policy != SettingsManager.RequiredChatEncryption.monocles_pq) {
            throw new IOException("Encryption policy is set by the account");
        }
        var devices = monoclesDevices(account, user);
        var current = devices.stream().map(OmemoSessions::monoclesFingerprint).toList();
        if (confirmingFingerprints && (current.isEmpty()
                || !new java.util.HashSet<>(current).equals(new java.util.HashSet<>(displayed)))) {
            throw new IOException("Monocles PQ devices changed during verification");
        }
        if (devices.isEmpty()) return false;
        var currentSession = session(account);
        var connection = currentSession.connection;
        var own = connection.getUser().asEntityBareJid();
        var peer = user.getJid().asEntityBareJidIfPossible();
        var storage = store();
        var local = MonoclesPqLocalKeys.loadOrCreate(storage, own, new java.security.SecureRandom());
        synchronized (currentSession.monoclesOutgoing) {
            if (!confirmingFingerprints) {
                if (!allMonoclesDevicesVerified(storage, own, peer, devices)) return false;
            }
            currentSession.publishPq(local, false);
            var active = loadMonoclesActive(currentSession, storage, own, peer, local.device());
            var retained = new HashMap<>(active);
            boolean changed = false;
            for (var device : devices) {
                if (!storage.hasMonoclesDevicePin(own, peer, device.id(), device.identity())) {
                    retained.remove(device.id());
                    changed = true;
                }
            }
            if (changed) {
                MonoclesPqSessionStore.save(storage, own, peer, local.device(), retained);
                currentSession.monoclesActive.put(peer, retained);
                currentSession.monoclesOutgoing.remove(peer);
            }
            if (confirmingFingerprints) {
                for (var device : devices) MonoclesPqDirectory.confirm(storage, own, peer, device, device);
            }
        }
        if (policy == SettingsManager.RequiredChatEncryption.chat) {
            if (chatRequirement(account, user) != ChatRequirement.MONOCLES_PQ) {
                saveRequirement(account, user, ChatRequirement.MONOCLES_PQ);
            }
        } else {
            if (confirmingFingerprints) notifyPolicyChanged(account, user, true);
        }
        return true;
    }

    private static boolean allMonoclesDevicesVerified(EncryptedOmemoStore storage,
            org.jxmpp.jid.EntityBareJid own, org.jxmpp.jid.EntityBareJid peer,
            List<MonoclesPqDirectory.Device> devices) throws IOException {
        for (var device : devices) {
            if (!storage.hasMonoclesDevicePin(own, peer, device.id(), device.identity())) return false;
        }
        return true;
    }

    public synchronized void clearChatRequirement(AccountJid account, UserJid user) {
        String key = setting(account, user.getBareUserJid());
        store().delete(key);
        required.remove(key);
        pendingRequired.remove(key);
    }
    private void saveRequirement(AccountJid account, UserJid user, ChatRequirement requirement) throws IOException {
        if (SettingsManager.requiredChatEncryption(account) != SettingsManager.RequiredChatEncryption.chat) {
            throw new IOException("Encryption policy is set by the account");
        }
        if (requirement != ChatRequirement.OFF && OTRManager.getInstance().blocksOmemo(account, user)) {
            throw new IOException("OTR is active or required");
        }
        synchronized (this) {
            String key = setting(account,user);
            store().write(key, new byte[]{requirement.storedValue});
            required.put(key, requirement);
            pendingRequired.remove(key);
        }
        notifyPolicyChanged(account, user, requirement != ChatRequirement.OFF);
    }

    private void notifyPolicyChanged(AccountJid account, UserJid user, boolean cancelUpload) {
        if (cancelUpload) com.xabber.android.service.UploadService.cancelForChat(account, user);
        org.greenrobot.eventbus.EventBus.getDefault().post(new OmemoPolicyChangedEvent(account, user));
    }
    private void protectTrustedLiveReply(Session session,Message original,Message plain,CarbonExtension.Direction direction) {
        Decrypted result = decrypted.get(plain);
        if (result == null || !result.trusted()) return;
        try {
            UserJid peer=UserJid.from(direction==CarbonExtension.Direction.sent?original.getTo():original.getFrom()).getBareUserJid();
            if (SettingsManager.requiredChatEncryption(session.item.getAccount()) != SettingsManager.RequiredChatEncryption.chat
                    || OTRManager.getInstance().blocksOmemo(session.item.getAccount(), peer)) return;
            AccountJid account = session.item.getAccount();
            String key = setting(account, peer);
            try {
                synchronized (this) {
                    if (chatRequirement(account, peer) != ChatRequirement.DEFAULT
                            && !pendingRequired.contains(key)) return;
                    var replyMode = result.protocol() == com.xabber.android.data.message.MessageEncryption.OMEMO_2_PQ
                            ? ChatRequirement.MONOCLES_PQ : ChatRequirement.AUTOMATIC;
                    required.put(key, replyMode);
                    pendingRequired.add(key);
                    store().write(key, new byte[]{replyMode.storedValue});
                    pendingRequired.remove(key);
                }
            }
            catch(IOException | StorageSecurityException e) {
                // The live session remains protected, and new queued messages
                // snapshot that protection even if persistent storage is full.
                Application.getInstance().onError(com.xabber.android.R.string.omemo_storage_error);
            }
            notifyPolicyChanged(account, peer, true);
        } catch(UserJid.UserJidCreateException e) { /* Already validated entity JIDs. */ }
    }
    private synchronized void setup() {
        if (serviceReady) return;
        SignalOmemoService.acknowledgeLicense(); // xabber-ng and this binding are GPLv3.
        SignalOmemoService.setup();
        ((SignalOmemoService) OmemoService.getInstance()).setOmemoStoreBackend(store());
        OmemoConfiguration.setIgnoreReadOnlyDevices(false);
        OmemoConfiguration.setDeleteStaleDevices(false);
        serviceReady = true;
    }
    /** Attach before login so offline stanzas cannot pass through as cleartext hints. */
    public synchronized void attach(ConnectionItem item, XMPPConnection connection) throws IOException {
        if (terminal || item.isRetired() || connection != item.getConnection()
                || Application.getInstance().isClosing()) throw new IOException("Connection cancelled");
        if (connections.containsKey(connection)) return;
        Session owner = accounts.get(accountKey(item.getAccount()));
        if (owner != null && !owner.stopped) throw new IOException("OMEMO supports one active connection per Jabber address. Remove the duplicate account before connecting.");
        setup();
        String key = "settings/" + encode(accountKey(item.getAccount())) + "/device";
        byte[] record = store().read(key);
        int deviceId;
        if (record == null) {
            if (!store().localDeviceIdsOf(item.getAccount().getFullJid().asBareJid()).isEmpty()) throw new IOException("OMEMO device identity is missing; existing keys were preserved");
            deviceId = 1 + new SecureRandom().nextInt(Integer.MAX_VALUE - 1);
            store().write(key,ByteBuffer.allocate(4).putInt(deviceId).array());
        } else {
            if (record.length != 4 || (deviceId = ByteBuffer.wrap(record).getInt()) <= 0) throw new IOException("Invalid OMEMO device identity");
        }
        OmemoManager manager = OmemoManager.getInstanceFor(connection,deviceId);
        final Session session = new Session(item, connection, manager);
        manager.setTrustCallback(session.trust);
        connection.addAsyncStanzaListener(stanza -> {
            Message original = (Message) stanza;
            if (session.stopped || !MessageTrust.isAcknowledgementFor(item.getAccount().getFullJid(), original)) return;
            Message plain = OmemoEnvelope.containsMonocles(original)
                    ? decryptMonocles(item.getAccount(), original, null) : decryptModern(item.getAccount(), original);
            if (plain == null || session.stopped) return;
            protectTrustedLiveReply(session,original,plain,CarbonExtension.Direction.received);
            com.xabber.android.data.message.ReceiptManager.getInstance().onDecryptedMessage(item, original);
            Application.getInstance().runOnUiThread(() -> {
                if (!terminal && !session.stopped && !Application.getInstance().isClosing()) {
                    MessageManager.getInstance().onStanza(item, plain);
                }
            });
        }, stanza -> stanza instanceof Message
                && (OmemoEnvelope.containsOmemo2(stanza) || OmemoEnvelope.containsMonocles(stanza)));
        manager.addOmemoMessageListener(new OmemoMessageListener() {
            @Override public void onOmemoMessageReceived(Stanza stanza, OmemoMessage.Received content) {
                if (!(stanza instanceof Message) || !MessageTrust.isAcknowledgementFor(item.getAccount().getFullJid(), (Message) stanza)) return;
                Message plain = session.materialize((Message) stanza,content);
                if (plain != null) {
                    protectTrustedLiveReply(session,(Message)stanza,plain,CarbonExtension.Direction.received);
                    com.xabber.android.data.message.ReceiptManager.getInstance().onDecryptedMessage(item, (Message) stanza);
                    Application.getInstance().runOnUiThread(() -> {
                        if (!terminal && !session.stopped && !Application.getInstance().isClosing()) {
                            MessageManager.getInstance().onStanza(item, plain);
                        }
                    });
                }
            }
            @Override public void onOmemoCarbonCopyReceived(CarbonExtension.Direction direction,
                    Message carbon, Message wrapper, OmemoMessage.Received content) {
                if (!MessageTrust.isCarbonFor(item.getAccount().getFullJid(),wrapper,carbon,direction)) return;
                Message plain = session.materialize(carbon,content);
                if (plain != null) {
                    protectTrustedLiveReply(session,carbon,plain,direction);
                    Application.getInstance().runOnUiThread(() -> {
                        if (!terminal && !session.stopped && !Application.getInstance().isClosing()) MessageManager.getInstance().processCarbonsMessage(item.getAccount(),plain,direction);
                    });
                }
            }
        });
        connection.addConnectionListener(new AbstractConnectionListener() {
            @Override public void authenticated(XMPPConnection connection, boolean resumed) {
                if (terminal || session.stopped || Application.getInstance().isClosing()) return;
                if (!resumed) session.authenticationGeneration++;
                long generation = session.authenticationGeneration;
                Application.getInstance().runInBackground(() -> prepareAuthenticatedSession(session, generation, 0));
                Application.getInstance().runInBackground(() -> preparePqPublication(session, generation, 0));
            }
        });
        connections.put(connection,session);
        accounts.put(accountKey(item.getAccount()),session);
    }
    private void preparePqPublication(Session session, long generation, int attempt) {
        var app = Application.getInstance();
        if (terminal || session.stopped || session.authenticationGeneration != generation
                || app.isClosing() || !session.connection.isAuthenticated()) return;
        var user = session.connection.getUser();
        if (user == null) return;
        try {
            var local = MonoclesPqLocalKeys.loadOrCreate(store(), user.asEntityBareJid(),
                    new java.security.SecureRandom());
            if (!session.stopped && session.authenticationGeneration == generation
                    && session.connection.isAuthenticated()) {
                session.publishPq(local, false);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            android.util.Log.w("OMEMO", "OMEMO 2-PQ publication: " + failure.getClass().getSimpleName());
            if (attempt < 3) {
                app.runOnUiThreadDelay(() -> app.runInBackground(
                        () -> preparePqPublication(session, generation, attempt + 1)), 4_000L << attempt);
            }
        }
    }

    private void prepareAuthenticatedSession(Session session, long generation, int attempt) {
        if (terminal || session.stopped || session.authenticationGeneration != generation
                || !session.connection.isAuthenticated()) return;
        boolean failed = false;
        try {
            session.initialize();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception failure) {
            failed = true;
            logKeyCheckFailure("OMEMO", "publication", failure);
        }
        try {
            session.publishModern();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception failure) {
            failed = true;
            logKeyCheckFailure("OMEMO_2", "publication", failure);
        }

        var app = Application.getInstance();
        if (failed && attempt < 3) {
            app.runOnUiThreadDelay(() -> app.runInBackground(
                    () -> prepareAuthenticatedSession(session, generation, attempt + 1)), 4_000L << attempt);
        }
        app.runOnUiThread(() -> {
            if (terminal || session.stopped || session.authenticationGeneration != generation
                    || app.isClosing()) return;
            for (AbstractChat chat : MessageManager.getInstance().getChats(session.item.getAccount())) {
                chat.sendMessages();
            }
        });
    }

    private synchronized Session session(AccountJid account) throws IOException {
        Session result = accounts.get(accountKey(account));
        if (terminal || Application.getInstance().isClosing() || result == null || result.stopped || !result.connection.isAuthenticated()) throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_connect));
        return result;
    }
    public Message encrypt(AccountJid account, UserJid user, Message plain,
                           SettingsManager.RequiredChatEncryption policy) throws IOException {
        try {
            if (policy == SettingsManager.RequiredChatEncryption.monocles_pq) {
                if (outgoingProtocol(account, user) != policy) {
                    throw new IOException("Monocles PQ is no longer enabled for this chat");
                }
                try {
                    return encryptMonocles(session(account), user, plain);
                } catch (Exception failure) {
                    String condition = failure instanceof org.jivesoftware.smack.XMPPException.XMPPErrorException stanzaError
                            ? " (" + stanzaError.getStanzaError().getCondition() + ")" : "";
                    android.util.Log.w("MonoclesPQ", "send: " + failure.getClass().getSimpleName() + condition
                            + " at " + (failure.getStackTrace().length == 0 ? "unknown" : failure.getStackTrace()[0]));
                    throw failure;
                }
            }
            if (policy == SettingsManager.RequiredChatEncryption.otr) {
                throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.ng_account_encryption_changed));
            }
            Session session = session(account);
            BareJid peer = user.getJid().asBareJid();
            BareJid own = account.getFullJid().asBareJid();
            var fileSharing = plain.getExtensions("file-sharing",
                    EncryptedFileSource.SHARING);
            try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
                if (policy == SettingsManager.RequiredChatEncryption.omemo2
                        || (policy == SettingsManager.RequiredChatEncryption.chat
                        && omemo2.Omemo2.usesModernProtocol(backend, own.toString(), peer.toString()))) {
                    session.publishModern();
                    var directory = new Omemo2PeerDirectory(session.connection);
                    String xml;
                    if (fileSharing.isEmpty()) {
                        xml = omemo2.Omemo2.encryptText(backend, directory, own.toString(), peer.toString(), plain.getBody());
                    } else {
                        if (fileSharing.size() != 1 || !(fileSharing.get(0) instanceof StandardExtensionElement sharing)
                                || !EncryptedFileSource.isProtectedFileSharing(sharing)) {
                            throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.ng_send_unsupported_omemo));
                        }
                        xml = omemo2.Omemo2.encryptFileSharing(backend, directory, own.toString(), peer.toString(),
                                plain.getBody() == null ? "" : plain.getBody(), sharing.toXML().toString());
                    }
                    return OmemoEnvelope.outgoing(plain, new org.jivesoftware.smackx.pubsub.SimplePayload(
                            "encrypted", OmemoEnvelope.OMEMO2_NAMESPACE, xml));
                }
            }
            if (!fileSharing.isEmpty()) {
                throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.ng_send_unsupported_omemo));
            }
            session.initialize();
            synchronized (session.manager) {
                refreshLegacyDeviceList(session, peer);
                if (!peer.equals(session.manager.getOwnJid())) refreshLegacyDeviceList(session, session.manager.getOwnJid());
                if (session.manager.getDevicesOf(peer).isEmpty()) throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_no_peer));
                Map<OmemoDevice,OmemoFingerprint> currentIdentities = new HashMap<>();
                java.util.Set<OmemoDevice> active = new java.util.HashSet<>(session.manager.getDevicesOf(peer));
                if (!peer.equals(session.manager.getOwnJid())) active.addAll(session.manager.getDevicesOf(session.manager.getOwnJid()));
                active.remove(session.manager.getOwnDevice());
                for (OmemoDevice device : active) {
                    OmemoFingerprint published;
                    try {
                        published = OmemoIdentityResolver.fetchAfterMissing(session.connection, device);
                    } catch (OmemoIdentityResolver.MissingBundleException absent) {
                        continue;
                    } catch (InterruptedException interrupted) {
                        throw interrupted;
                    } catch (Exception unavailable) {
                        throw new IOException(Application.getInstance().getString(
                                com.xabber.android.R.string.omemo_send_bundle_unavailable,
                                device.getJid().toString(), device.getDeviceId()),
                                unavailable);
                    }
                    OmemoFingerprint stored=cachedFingerprint(session,device);
                    if(stored!=null && !stored.equals(published)) {
                        session.trust.setTrust(device,stored,TrustState.untrusted);
                        session.trust.setTrust(device,published,TrustState.undecided);
                        throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_changed));
                    }
                    currentIdentities.put(device,published);
                }
                if (currentIdentities.keySet().stream().noneMatch(device -> peer.equals(device.getJid()))) {
                    throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_no_target));
                }
                OmemoMessage.Sent content = org.jivesoftware.smackx.omemo.LegacyOmemoRecipients.encrypt(
                        session.manager, new java.util.HashSet<>(currentIdentities.keySet()), plain.getBody());
                if (content.isMissingRecipients() || !currentIdentities.keySet().equals(content.getIntendedDevices())) {
                    throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_partial));
                }
                for (OmemoDevice device : content.getIntendedDevices()) {
                    OmemoFingerprint actual=session.manager.getFingerprint(device);
                    if (actual == null || !actual.equals(currentIdentities.get(device))) {
                        if(actual!=null)session.trust.setTrust(device,actual,TrustState.undecided);
                        throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_race));
                    }
                }
                return OmemoEnvelope.outgoing(plain,content.getElement());
            }
        } catch (org.jivesoftware.smackx.omemo.exceptions.UndecidedOmemoIdentityException undecided) {
            java.util.List<Integer> ids = new java.util.ArrayList<>();
            for (OmemoDevice device : undecided.getUndecidedDevices()) ids.add(device.getDeviceId());
            java.util.Collections.sort(ids);
            throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_verify_devices,
                    android.text.TextUtils.join(", ", ids)), undecided);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_interrupt));
        } catch (IOException e) { throw e;
        } catch (Exception e) {
            String reason = e.getMessage();
            int message = com.xabber.android.R.string.omemo_send_failure;
            if (reason != null && (reason.contains("device is untrusted") || reason.contains("device is blocked"))) {
                message = com.xabber.android.R.string.omemo_send_partial;
            } else if (reason != null && reason.contains("empty OMEMO2 device list")) {
                message = com.xabber.android.R.string.omemo_send_no_peer;
            }
            throw new IOException(Application.getInstance().getString(message));
        }
    }
    public static boolean containsEncrypted(Stanza stanza) { return OmemoEnvelope.containsEncrypted(stanza); }
    public static boolean isDecrypted(Message message) { return decrypted.containsKey(message); }

    public static com.xabber.android.data.message.MessageEncryption decryptedProtocol(Message message) {
        Decrypted result = decrypted.get(message);
        return result == null ? null : result.protocol();
    }

    public static com.xabber.android.data.message.MessageEncryption envelopeProtocol(Stanza message) {
        if (OmemoEnvelope.containsMonocles(message)) return com.xabber.android.data.message.MessageEncryption.OMEMO_2_PQ;
        if (OmemoEnvelope.containsOmemo2(message)) return com.xabber.android.data.message.MessageEncryption.OMEMO_2;
        if (message.hasExtension("encrypted", NAMESPACE)) return com.xabber.android.data.message.MessageEncryption.OMEMO;
        return null;
    }
    /** Authenticated file keys stay out of stanzas that can be serialized into local history. */
    public static StandardExtensionElement getProtectedFileSharing(Message message) {
        return protectedFileSharing.get(message);
    }
    /** Only call after the MAM carrier and archive identity have been authenticated. */
    public Message decryptArchived(AccountJid account, Message message, java.time.Instant archiveTime) {
        if (!containsEncrypted(message)) return message;
        if (account == null) return null;
        if (OmemoEnvelope.containsMonocles(message)) {
            return archiveTime == null ? null : decryptMonocles(account, message, archiveTime);
        }
        if (OmemoEnvelope.containsOmemo2(message)) return decryptModern(account,message);
        try {
            Session session = session(account);
            session.initialize();
            OmemoElement element = message.getExtension(OmemoElement.NAME_ENCRYPTED,NAMESPACE);
            synchronized (session.manager) { return session.materialize(message,session.manager.decrypt(message.getFrom().asBareJid(),element)); }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); return null;
        } catch (Exception e) { return null; } // Preserve existing local history on replay or missing old keys.
    }
    private synchronized Message decryptModern(AccountJid account, Message original) {
        if (terminal || Application.getInstance().isClosing() || original.getFrom() == null
                || !original.getFrom().isEntityJid()
                || (original.getType() != Message.Type.normal && original.getType() != Message.Type.chat)) return null;
        List<org.jivesoftware.smack.packet.ExtensionElement> encrypted =
                original.getExtensions("encrypted", OmemoEnvelope.OMEMO2_NAMESPACE);
        if (encrypted.size() != 1) return null;
        BareJid own = account.getFullJid().asBareJid();
        try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
            var content = omemo2.Omemo2.decryptContent(backend, own.toString(),
                    original.getFrom().asBareJid().toString(), encrypted.get(0).toXML().toString());
            if (content.getNeedsBundleRefresh()) {
                Session active = accounts.get(accountKey(account));
                if (active != null) active.refreshModernPublication();
            }            var file = parseProtectedFileSharing(content.getFileSharingXML());
            if (content.getBody().isEmpty() && file == null) return null;
            Message result = OmemoEnvelope.incoming(original, content.getBody());
            if (file != null) protectedFileSharing.put(result, file);
            decrypted.put(result, new Decrypted(true, envelopeProtocol(original)));
            return result;
        } catch (Exception unavailable) {
            return null;
        }
    }

    private static StandardExtensionElement parseProtectedFileSharing(String xml) {
        if (xml.isEmpty()) return null;
        try {
            var parser = org.jivesoftware.smack.util.PacketParserUtils.getParserFor(xml);
            var sharing = org.jivesoftware.smack.parsing.StandardExtensionElementProvider.INSTANCE
                    .parse(parser, parser.getDepth(), org.jivesoftware.smack.packet.XmlEnvironment.EMPTY);
            return EncryptedFileSource.isProtectedFileSharing(sharing)
                    ? sharing : null;
        } catch (Exception malformed) {
            return null;
        }
    }

    public int attachmentReadinessError(AccountJid account, UserJid peer) {
        try {
            List<Device> remote = modernDevices(account, peer);
            if (remote.isEmpty()) return com.xabber.android.R.string.ng_protected_no_devices;
            List<Device> own = modernOwnDevices(account);
            boolean trusted = remote.stream().allMatch(device -> device.trust == TrustState.trusted)
                    && own.stream().allMatch(device -> device.trust == TrustState.trusted);
            if (!trusted || !usesModernProtocol(account, peer)) {
                return com.xabber.android.R.string.ng_protected_verify_devices;
            }
            return 0;
        } catch (org.jivesoftware.smack.XMPPException.XMPPErrorException error) {
            var condition = error.getStanzaError().getCondition();
            if (condition == org.jivesoftware.smack.packet.StanzaError.Condition.item_not_found
                    || condition == org.jivesoftware.smack.packet.StanzaError.Condition.feature_not_implemented) {
                return com.xabber.android.R.string.ng_protected_no_devices;
            }
            return com.xabber.android.R.string.ng_protected_pep_unavailable;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return com.xabber.android.R.string.ng_protected_pep_unavailable;
        } catch (Exception unavailable) {
            return com.xabber.android.R.string.ng_protected_pep_unavailable;
        }
    }

    public boolean usesModernProtocol(AccountJid account, UserJid peer) throws Exception {
        var policy = outgoingProtocol(account, peer);
        if (policy != SettingsManager.RequiredChatEncryption.chat) return policy == SettingsManager.RequiredChatEncryption.omemo2;
        BareJid own = account.getFullJid().asBareJid();
        try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
            return omemo2.Omemo2.usesModernProtocol(backend, own.toString(), peer.getJid().asBareJid().toString());
        }
    }

    public String localModernFingerprint(AccountJid account) throws Exception {
        BareJid own = account.getFullJid().asBareJid();
        try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
            return fingerprintHex(omemo2.Omemo2.identityPublicKey(backend, own.toString()));
        }
    }

    public long localModernDeviceId(AccountJid account) throws Exception {
        BareJid own = account.getFullJid().asBareJid();
        try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
            return omemo2.Omemo2.localBundle(backend, own.toString()).getDeviceID();
        }
    }

    public void removeOwnDevice(AccountJid account, Device device) throws Exception {
        BareJid own = account.getFullJid().asBareJid();
        if (!own.equals(device.address.getJid())) throw new IOException("Not an own OMEMO device");
        int target = device.address.getDeviceId();
        if (device.modernKey != null) {
            Session session = session(account);
            new Omemo2PeerDirectory(session.connection).removeOwnDevice(
                    own.toString(), target, localModernDeviceId(account));
            return;
        }
        removeOwnLegacyDevice(account, target);
    }

    public void removeOwnLegacyDevice(AccountJid account, int target) throws Exception {
        if (target <= 0) throw new IOException("Invalid legacy OMEMO device ID");
        BareJid own = account.getFullJid().asBareJid();
        Session session = session(account);
        session.initialize();
        synchronized (session.manager) {
            int current = session.manager.getDeviceId();
            if (target == current) throw new IOException("Cannot remove the current OMEMO device");
            String node = org.jivesoftware.smackx.omemo.util.OmemoConstants.PEP_NODE_DEVICE_LIST;
            var publisher = org.jivesoftware.smackx.pubsub.PubSubManager
                    .getInstanceFor(session.connection, own.asEntityBareJidIfPossible()).getLeafNode(node);
            java.util.List<org.jivesoftware.smackx.pubsub.Item> items = publisher.getItems(1);
            if (items.isEmpty() || !(items.get(0) instanceof org.jivesoftware.smackx.pubsub.PayloadItem<?> item)
                    || !(item.getPayload() instanceof org.jivesoftware.smackx.omemo.element.OmemoDeviceListElement list)) {
                throw new IOException("Unexpected OMEMO device list");
            }
            var updated = list.copyDeviceIds();
            if (!updated.contains(current)) throw new IOException("Current OMEMO device missing from the list");
            if (updated.remove(target)) {
                var payload = new org.jivesoftware.smackx.omemo.element.OmemoDeviceListElement_VAxolotl(updated);
                publisher.publish(new org.jivesoftware.smackx.pubsub.PayloadItem<>(item.getId(), payload));
                session.manager.requestDeviceListUpdateFor(own);
            }
        }
    }

    private static String fingerprintHex(byte[] key) {
        StringBuilder hex = new StringBuilder(key.length * 2);
        for (byte b : key) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return hex.toString();
    }

    public List<Device> modernDevices(AccountJid account, UserJid user) throws Exception {
        return modernDevices(account, user.getJid().asBareJid());
    }

    public List<Device> modernOwnDevices(AccountJid account) throws Exception {
        return modernDevices(account, account.getFullJid().asBareJid());
    }

    public void republishOwnDevices(AccountJid account, ChatRequirement mode) throws Exception {
        try {
            var session = session(account);
            switch (mode) {
                case OMEMO -> session.initialize(true);
                case OMEMO_2 -> {
                    session.modernBundleRevision.incrementAndGet();
                    session.publishModern();
                }
                default -> throw new IllegalArgumentException("Expected OMEMO or OMEMO 2");
            }
        } catch (InterruptedException stopped) {
            throw stopped;
        } catch (Exception failure) {
            logKeyCheckFailure(mode.name(), "manual-publication", failure);
            throw failure;
        }
    }

    public enum Availability { VERIFIED, REVIEW, PARTIAL, EMPTY, FAILED, DENIED }

    public Availability availability(AccountJid account, UserJid user, ChatRequirement mode)
            throws InterruptedException {
        try {
            if (mode == ChatRequirement.MONOCLES_PQ) {
                var devices = monoclesDevices(account, user);
                var own = session(account).connection.getUser().asEntityBareJid();
                var peer = user.getJid().asEntityBareJidIfPossible();
                if (devices.isEmpty()) return Availability.EMPTY;
                return allMonoclesDevicesVerified(store(), own, peer, devices)
                        ? Availability.VERIFIED : Availability.REVIEW;
            }
            if (mode == ChatRequirement.OMEMO_2) {
                var modern = checkModernDevices(account, user);
                return summarize(modern.devices(), modern.unavailable().size(), null);
            }
            if (mode != ChatRequirement.OMEMO) return Availability.FAILED;
            var legacy = checkLegacyPeerDevices(account, user);
            return summarize(legacy.devices(), legacy.unavailable().size(), legacy.error());
        } catch (InterruptedException stopped) {
            throw stopped;
        } catch (Exception failure) {
            logKeyCheckFailure(mode.name(), "device-list", failure);
            return legacyListStatus(failure) == LegacyListStatus.ACCESS_DENIED
                    ? Availability.DENIED : Availability.FAILED;
        }
    }

    public LegacyDeviceCheck checkLegacyPeerDevices(AccountJid account, UserJid user) throws Exception {
        var session = session(account);
        synchronized (session.manager) {
            return checkLegacyDevices(session, user.getJid().asBareJid());
        }
    }

    private static void logKeyCheckFailure(String protocol, String stage, Exception failure) {
        String condition = failure instanceof Omemo2PeerDirectory.DirectoryResponseException response
                ? response.getMessage() : failure instanceof XMPPException.XMPPErrorException xmpp
                && xmpp.getStanzaError() != null
                ? String.valueOf(xmpp.getStanzaError().getCondition()) : failure.getClass().getSimpleName();
        com.xabber.android.data.log.LogManager.iString("OMEMO", protocol + " " + stage + ": " + condition);
    }

    static Availability summarize(List<Device> devices, int unavailable, LegacyListStatus error) {
        if (error == LegacyListStatus.ACCESS_DENIED) return Availability.DENIED;
        if (error != null) return Availability.FAILED;
        if (devices.isEmpty()) return unavailable > 0 ? Availability.FAILED : Availability.EMPTY;
        if (unavailable > 0) return Availability.PARTIAL;
        for (Device device : devices) {
            if (device.changed || device.trust != TrustState.trusted) return Availability.REVIEW;
        }
        return Availability.VERIFIED;
    }

    public record DeviceCheck(List<Device> devices, List<Long> unavailable) {}

    public DeviceCheck checkModernDevices(AccountJid account, UserJid user) throws Exception {
        List<Long> unavailable = new ArrayList<>();
        List<Device> devices = readModernDevices(account, user.getJid().asBareJid(), unavailable);
        return new DeviceCheck(List.copyOf(devices), List.copyOf(unavailable));
    }

    private List<Device> modernDevices(AccountJid account, BareJid peer) throws Exception {
        try {
            return readModernDevices(account, peer, null);
        } catch (InterruptedException stopped) {
            throw stopped;
        } catch (Exception failure) {
            logKeyCheckFailure("OMEMO_2",
                    account.getFullJid().asBareJid().equals(peer) ? "own-devices" : "peer-devices", failure);
            throw failure;
        }
    }

    private List<Device> readModernDevices(AccountJid account, BareJid peer, List<Long> unavailable)
            throws Exception {
        BareJid own = account.getFullJid().asBareJid();
        Omemo2PeerDirectory directory = new Omemo2PeerDirectory(session(account).connection);
        List<Device> result = new ArrayList<>();
        try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
            String publishedList;
            try {
                publishedList = directory.deviceListXML(peer.toString());
            } catch (org.jivesoftware.smack.XMPPException.XMPPErrorException error) {
                if (!own.equals(peer) && error.getStanzaError() != null
                        && error.getStanzaError().getCondition()
                        == org.jivesoftware.smack.packet.StanzaError.Condition.item_not_found) {
                    return result;
                }
                throw error;
            }
            omemo2.DeviceList list = omemo2.Omemo2.parseDeviceList(publishedList);
            long localDeviceId = own.equals(peer)
                    ? omemo2.Omemo2.localBundle(backend, own.toString()).getDeviceID() : -1;
            for (int i = 0; i < list.count(); i++) {
                long id = list.id(i);
                if (id == localDeviceId) continue;
                byte[] key;
                try {
                    key = omemo2.Omemo2.peerIdentityKey(directory, peer.toString(), id);
                } catch (InterruptedException interrupted) {
                    throw interrupted;
                } catch (Exception failure) {
                    if (unavailable == null || Thread.currentThread().isInterrupted()) throw failure;
                    logKeyCheckFailure("OMEMO_2", "peer-bundle", failure);
                    unavailable.add(id);
                    continue;
                }
                String decision = omemo2.Omemo2.peerTrust(backend, own.toString(), peer.toString(), id, key);
                boolean changed = "changed".equals(decision);
                result.add(new Device(new OmemoDevice(peer, (int) id), new OmemoFingerprint(fingerprintHex(key)),
                        changed ? TrustState.undecided : TrustState.valueOf(decision), changed, key));
            }
        }
        return result;
    }

    public Snapshot devices(AccountJid account, UserJid user) throws Exception {
        Session session;
        try {
            session = session(account);
        } catch (IOException offline) {
            throw new LegacyDeviceLoadException(LegacyListStatus.OFFLINE, offline);
        }
        try {
            session.initialize();
        } catch (InterruptedException interrupted) {
            throw interrupted;
        } catch (Exception failure) {
            LegacyListStatus status = legacyListStatus(failure);
            throw new LegacyDeviceLoadException(
                    status == null || status == LegacyListStatus.REQUEST_FAILED
                            ? LegacyListStatus.INITIALIZATION_FAILED : status, failure);
        }
        synchronized (session.manager) {
            BareJid peer = user.getJid().asBareJid();
            BareJid own = session.manager.getOwnJid();
            LegacyDeviceCheck ownCheck = checkLegacyDevices(session, own);
            LegacyDeviceCheck peerCheck = own.equals(peer) ? ownCheck : checkLegacyDevices(session, peer);
            return new Snapshot(session.manager.getDeviceId(), session.manager.getOwnFingerprint().toString(),
                    ownCheck, peerCheck);
        }
    }

    private static LegacyDeviceCheck checkLegacyDevices(Session session, BareJid jid) throws InterruptedException {
        List<Device> devices = new ArrayList<>();
        List<Integer> unavailable = new ArrayList<>();
        List<Integer> missing = new ArrayList<>();
        try {
            refreshLegacyDeviceList(session, jid);
            addDevices(session, jid, devices, unavailable, missing);
            return new LegacyDeviceCheck(devices, unavailable, missing, null);
        } catch (InterruptedException interrupted) {
            throw interrupted;
        } catch (Exception failure) {
            logKeyCheckFailure("OMEMO", "device-list", failure);
            return new LegacyDeviceCheck(List.of(), List.of(), List.of(), legacyListStatus(failure));
        }
    }

    private static void refreshLegacyDeviceList(Session session, BareJid jid) throws Exception {
        try {
            session.manager.requestDeviceListUpdateFor(jid);
        } catch (XMPPException.XMPPErrorException error) {
            if (error.getStanzaError() == null
                    || error.getStanzaError().getCondition()
                    != org.jivesoftware.smack.packet.StanzaError.Condition.not_allowed) throw error;
            var ids = OmemoIdentityResolver.fetchDeviceIds(session.connection, jid);
            var store = INSTANCE.store();
            var own = session.manager.getOwnDevice();
            var cached = store.loadCachedDeviceList(own, jid);
            cached.merge(ids);
            store.storeCachedDeviceList(own, jid, cached);
        }
    }

    static LegacyListStatus legacyListStatus(Exception failure) {
        if (failure instanceof XMPPException.XMPPErrorException xmpp && xmpp.getStanzaError() != null) {
            return switch (xmpp.getStanzaError().getCondition()) {
                case item_not_found -> null;
                case forbidden, not_authorized, subscription_required -> LegacyListStatus.ACCESS_DENIED;
                default -> LegacyListStatus.REQUEST_FAILED;
            };
        }
        if (failure instanceof SmackException.NotConnectedException) return LegacyListStatus.OFFLINE;
        if (failure instanceof SmackException.NoResponseException) return LegacyListStatus.TIMEOUT;
        return LegacyListStatus.REQUEST_FAILED;
    }
    private static OmemoFingerprint cachedFingerprint(Session session,OmemoDevice device) throws Exception {
        try { return INSTANCE.store().getFingerprint(session.manager.getOwnDevice(),device); }
        catch (org.jivesoftware.smackx.omemo.exceptions.NoIdentityKeyException missing) { return null; }
    }
    private static void addDevices(Session session, BareJid jid, List<Device> target,
                                   List<Integer> unavailable, List<Integer> missing) throws Exception {
        for (OmemoDevice device : session.manager.getDevicesOf(jid)) {
            if (device.equals(session.manager.getOwnDevice())) continue;
            OmemoFingerprint published;
            try {
                published = OmemoIdentityResolver.fetch(session.connection, device);
            } catch (InterruptedException interrupted) {
                throw interrupted;
            } catch (OmemoIdentityResolver.MissingBundleException absent) {
                unavailable.add(device.getDeviceId());
                missing.add(device.getDeviceId());
                continue;
            } catch (Exception failure) {
                logKeyCheckFailure("OMEMO", "bundle", failure);
                unavailable.add(device.getDeviceId());
                continue;
            }
            OmemoFingerprint stored=cachedFingerprint(session,device);
            boolean changed=stored!=null&&!stored.equals(published);
            if(changed) {
                session.trust.setTrust(device,stored,TrustState.untrusted);
                if(session.trust.getTrust(device,published)==TrustState.trusted)session.trust.setTrust(device,published,TrustState.undecided);
            }
            target.add(new Device(device,published,session.trust.getTrust(device,published),changed));
        }
        Collections.sort(target,(a,b) -> a.address.toString().compareTo(b.address.toString()));
    }
    public void setTrust(AccountJid account, Device device, boolean trusted) throws Exception {
        if (device.modernKey != null) {
            BareJid own = account.getFullJid().asBareJid();
            try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
                omemo2.Omemo2.setPeerTrust(backend, trusted ? new Omemo2PeerDirectory(session(account).connection) : null,
                        own.toString(), device.address.getJid().toString(), device.address.getDeviceId(), device.modernKey, trusted);
            }
            return;
        }
        Session session = session(account);
        synchronized (session.manager) {
            // Re-fetch the actual published bundle, not Smack's cached fingerprint.
            if (!device.fingerprint.equals(OmemoIdentityResolver.fetch(session.connection,device.address)))
                throw new IOException("Device identity changed; refresh and verify its new fingerprint.");
            OmemoFingerprint previous=cachedFingerprint(session,device.address);
            if(previous!=null && !previous.equals(device.fingerprint))session.trust.setTrust(device.address,previous,TrustState.untrusted);
            if(!trusted) {session.trust.setTrust(device.address,device.fingerprint,TrustState.untrusted);return;}
            if(previous==null || !previous.equals(device.fingerprint)) {
                session.manager.rebuildSessionWith(device.address);
                OmemoFingerprint actual=session.manager.getFingerprint(device.address);
                if(!device.fingerprint.equals(actual)) {
                    if(actual!=null)session.trust.setTrust(device.address,actual,TrustState.undecided);
                    throw new IOException("Device identity changed during session creation; no trust was transferred.");
                }
            }
            session.trust.setTrust(device.address,device.fingerprint,TrustState.trusted);
        }
    }
    public enum LegacyListStatus { ACCESS_DENIED, OFFLINE, TIMEOUT, REQUEST_FAILED, INITIALIZATION_FAILED }

    public static final class LegacyDeviceLoadException extends IOException {
        private final LegacyListStatus status;

        LegacyDeviceLoadException(LegacyListStatus status, Exception cause) {
            super(cause);
            this.status = status;
        }

        public LegacyListStatus status() {
            return status;
        }
    }

    public record LegacyDeviceCheck(List<Device> devices, List<Integer> unavailable, List<Integer> missing, LegacyListStatus error) { }

    public record Snapshot(int deviceId, String fingerprint, LegacyDeviceCheck own, LegacyDeviceCheck peer) { }
    public static final class Device {
        public final OmemoDevice address; public final OmemoFingerprint fingerprint; public final TrustState trust; public final boolean changed;
        private final byte[] modernKey;
        Device(OmemoDevice address,OmemoFingerprint fingerprint,TrustState trust,boolean changed) { this(address,fingerprint,trust,changed,null); }
        Device(OmemoDevice address,OmemoFingerprint fingerprint,TrustState trust,boolean changed,byte[] key) { this.address=address;this.fingerprint=fingerprint;this.trust=trust;this.changed=changed;this.modernKey=key; }
    }
    /** Stop retaining a connection after an account resource/transport is rebuilt. */
    public void detach(XMPPConnection connection) {
        stopListeners(releaseSession(connection));
    }

    private synchronized Session releaseSession(XMPPConnection connection) {
        Session old = connections.remove(connection);
        if (old != null) {
            old.stopped = true;
            accounts.remove(accountKey(old.item.getAccount()), old);
        }
        return old;
    }

    private void stopListeners(Session session) {
        if (session != null) {
            synchronized (session.manager) {
                session.manager.stopStanzaAndPEPListeners();
            }
        }
    }

    @Override public void onAccountRemoved(com.xabber.android.data.account.AccountItem account) {
        Session old = releaseSession(account.getConnection());
        if (old != null) Application.getInstance().runInBackground(() -> stopListeners(old));
    }
    @Override public void onWipe() {
        final List<Session> sessions;
        final EncryptedOmemoStore existing;
        synchronized(this) {
            terminal=true;
            sessions=new ArrayList<>(connections.values());
            existing=store;
        }
        for(Session session:sessions) synchronized(session.manager) { session.manager.stopStanzaAndPEPListeners(); }
        Omemo2StateBackend.wipe(Application.getInstance());
        if(existing!=null) existing.wipe();
        else new EncryptedOmemoStore(Application.getInstance()).wipe();
        synchronized(this) { connections.clear();accounts.clear();required.clear();pendingRequired.clear();decrypted.clear();protectedFileSharing.clear(); }
    }

    private Message encryptMonocles(Session session, UserJid user, Message plain) throws Exception {
        if (plain.getBody() == null || !plain.getExtensions("file-sharing", EncryptedFileSource.SHARING).isEmpty()) {
            throw new IOException("Monocles PQ currently supports text messages");
        }
        var own = session.connection.getUser().asEntityBareJid();
        var peer = user.getJid().asEntityBareJidIfPossible();
        if (peer == null || !peer.equals(plain.getTo().asBareJid())) {
            throw new IOException("Invalid Monocles PQ recipient");
        }
        synchronized (session.monoclesOutgoing) {
            var pending = session.monoclesOutgoing.get(peer);
            var random = new java.security.SecureRandom();
            var storage = store();
            var devices = MonoclesPqDirectory.fetch(session.connection, peer);
            MonoclesPqDirectory.verifiedRecipients(storage, own, peer, devices);
            var deviceIds = new HashSet<Integer>();
            for (var device : devices) deviceIds.add(device.id());
            var local = MonoclesPqLocalKeys.loadOrCreate(storage, own, random);
            session.publishPq(local, false);
            if (pending != null && pending.stanzaId().equals(plain.getStanzaId())
                    && pending.deviceIds().equals(deviceIds)) {
                return OmemoEnvelope.outgoing(plain, pending.envelope());
            }
            byte[] content = MonoclesPqText.encode(own, peer, plain.getBody(), java.time.Instant.now(), random);
            try {
                var active = loadMonoclesActive(session, storage, own, peer, local.device());
                var prepared = MonoclesPqSend.first(storage, own, peer, local.device(), local.device(),
                        local.identity(), local.pqIdentity(), devices, active, content, random);
                MonoclesPqSessionStore.save(storage, own, peer, local.device(), prepared.sessions());
                session.monoclesActive.put(peer, new HashMap<>(prepared.sessions()));
                var encrypted = OmemoEnvelope.outgoing(plain, prepared.envelope());
                session.monoclesOutgoing.put(peer, new PendingMonocles(plain.getStanzaId(), Set.copyOf(deviceIds), prepared.envelope()));
                return encrypted;
            } finally {
                java.util.Arrays.fill(content, (byte) 0);
            }
        }
    }

    private Message decryptMonocles(AccountJid account, Message original, java.time.Instant archiveTime) {
        if (original.getFrom() == null || original.getType() != Message.Type.chat
                && original.getType() != Message.Type.normal) return null;
        if (original.hasExtension("encrypted", NAMESPACE) || OmemoEnvelope.containsOmemo2(original)) return null;
        try {
            var user = UserJid.from(original.getFrom()).getBareUserJid();
            if (MUCManager.getInstance().hasRoom(account, user)) return null;
            var session = session(account);
            var own = session.connection.getUser().asEntityBareJid();
            var peer = original.getFrom().asEntityBareJidIfPossible();
            if (peer == null || peer.equals(own)) return null;
            var encrypted = original.getExtensions("encrypted", MonoclesPqDeviceList.NAMESPACE);
            if (encrypted.size() != 1) return null;
            var parser = org.jivesoftware.smack.util.PacketParserUtils.getParserFor(encrypted.get(0).toXML().toString());
            var incoming = MonoclesPqEnvelope.parse(org.jivesoftware.smack.parsing.StandardExtensionElementProvider
                    .INSTANCE.parse(parser, parser.getDepth(), org.jivesoftware.smack.packet.XmlEnvironment.EMPTY));
            synchronized (session.monoclesOutgoing) {
                var storage = store();
                var local = MonoclesPqLocalKeys.loadOrCreate(storage, own, new java.security.SecureRandom());
                var address = new MonoclesPqReceive.Address(own, peer, local.device(), incoming.senderDevice());
                var active = loadMonoclesActive(session, storage, own, peer, local.device());
                var state = active.get(incoming.senderDevice());
                var key = MonoclesPqReceive.keyForDevice(own, local.device(), incoming);
                MonoclesPqReceive.Received received;
                if (key.keyExchange()) {
                    if (!MonoclesPqDeviceList.fetch(session.connection, peer).contains(incoming.senderDevice())) return null;
                    var bundle = MonoclesPqBundle.fetch(session.connection, peer, incoming.senderDevice());
                    received = MonoclesPqReceive.openFirst(storage, own, peer, local.device(), bundle, incoming,
                            local, state);
                } else {
                    if (state == null) return null;
                    received = MonoclesPqReceive.openNext(state, address, incoming, local.identity().privateKey());
                }
                String text = null;
                if (received.plaintext() != null) {
                    var now = java.time.Instant.now();
                    try {
                        text = MonoclesPqText.decode(received.plaintext(), peer, own,
                                archiveTime == null ? now : archiveTime, now);
                    } finally {
                        java.util.Arrays.fill(received.plaintext(), (byte) 0);
                    }
                }
                var updated = new HashMap<>(active);
                updated.put(incoming.senderDevice(), received.session());
                MonoclesPqSessionStore.save(storage, own, peer, local.device(), updated);
                session.monoclesActive.put(peer, updated);
                if (text == null) return null;
                var result = OmemoEnvelope.incoming(original, text);
                decrypted.put(result, new Decrypted(true, envelopeProtocol(original)));
                return result;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception invalid) {
            return null;
        }
    }

    private static Map<Integer, MonoclesPqReceive.Session> loadMonoclesActive(Session session,
            EncryptedOmemoStore storage, org.jxmpp.jid.EntityBareJid own,
            org.jxmpp.jid.EntityBareJid peer, int localDevice) throws Exception {
        var active = session.monoclesActive.get(peer);
        if (active == null) {
            active = MonoclesPqSessionStore.load(storage, own, peer, localDevice);
            session.monoclesActive.put(peer, active);
        }
        return active;
    }

    private record PendingMonocles(String stanzaId, Set<Integer> deviceIds, StandardExtensionElement envelope) {}

    private final class Session {
        final ConnectionItem item; final XMPPConnection connection; final OmemoManager manager; volatile boolean stopped;
        volatile long authenticationGeneration;
        private long legacyPublication = -1;
        private final Object modernPublicationLock = new Object();
        private final java.util.concurrent.atomic.AtomicLong modernBundleRevision =
                new java.util.concurrent.atomic.AtomicLong();
        private long modernPublication = -1;
        private long publishedModernRevision = -1;
        private final Object pqPublicationLock = new Object();
        private long pqPublication = -1;
        final OmemoTrustCallback trust;
        final Map<BareJid, PendingMonocles> monoclesOutgoing = new HashMap<>();
        final Map<BareJid, Map<Integer, MonoclesPqReceive.Session>> monoclesActive = new HashMap<>();
        Session(ConnectionItem item, XMPPConnection connection, OmemoManager manager) {
            this.item=item;this.connection=connection;this.manager=manager;
            trust=new OmemoTrustCallback() {
                private String key(OmemoDevice d,OmemoFingerprint fingerprint) {
                    return "trust/"+encode(accountKey(item.getAccount()))+"/"+encode(d.getJid().toString())+"/"+d.getDeviceId()+"/"+encode(fingerprint.toString());
                }
                @Override public TrustState getTrust(OmemoDevice device,OmemoFingerprint fingerprint) {
                    try {
                        byte[] value=store().read(key(device,fingerprint));
                        if(value==null) return TrustState.undecided;
                        return TrustState.valueOf(new String(value,StandardCharsets.US_ASCII));
                    } catch(Exception e) { throw new StorageSecurityException("Device trust could not be authenticated; sending is blocked"); }
                }
                @Override public void setTrust(OmemoDevice device,OmemoFingerprint fingerprint,TrustState state) {
                    try { store().write(key(device,fingerprint),state.name().getBytes(StandardCharsets.US_ASCII)); }
                    catch(IOException e) { throw new StorageSecurityException("Device trust could not be stored; sending is blocked"); }
                }
            };
        }
        private long publicationGeneration() throws IOException {
            if (terminal || stopped || Application.getInstance().isClosing() || !connection.isAuthenticated()) {
                throw new IOException("OMEMO connection is unavailable");
            }
            return authenticationGeneration;
        }

        void initialize() throws Exception {
            initialize(false);
        }

        void initialize(boolean force) throws Exception {
            synchronized (manager) {
                long generation = publicationGeneration();
                if (!force && legacyPublication == generation) return;
                if (legacyPublication >= 0) manager.stopStanzaAndPEPListeners();
                legacyPublication = -1;
                manager.initialize();
                store().markInitialized(manager.getOwnDevice());
                legacyPublication = generation;
            }
        }

        void publishModern() throws Exception {
            synchronized (modernPublicationLock) {
                long generation = publicationGeneration();
                long revision = modernBundleRevision.get();
                if (modernPublication == generation && publishedModernRevision == revision) return;
                var own = item.getAccount().getFullJid().asBareJid();
                try (var backend = new Omemo2StateBackend(Application.getInstance(), own)) {
                    new Omemo2PeerDirectory(connection).publishLocal(backend, own.toString());
                }
                modernPublication = generation;
                publishedModernRevision = revision;
            }
        }

        void refreshModernPublication() {
            modernBundleRevision.incrementAndGet();
            long generation = authenticationGeneration;
            Application.getInstance().runInBackground(() -> {
                try {
                    publishModern();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (Exception failure) {
                    android.util.Log.w("OMEMO", "Bundle refresh: " + failure.getClass().getSimpleName());
                    var app = Application.getInstance();
                    app.runOnUiThreadDelay(() -> app.runInBackground(
                            () -> prepareAuthenticatedSession(this, generation, 1)), 4_000L);
                }
            });
        }

        void publishPq(MonoclesPqLocalKeys.Keys local, boolean force) throws Exception {
            synchronized (pqPublicationLock) {
                long generation = publicationGeneration();
                if (!force && pqPublication == generation) return;
                pqPublication = -1;
                MonoclesPqDirectory.publishLocal(connection, local.device(), local.bundle());
                pqPublication = generation;
            }
        }

        Message materialize(Message original,OmemoMessage.Received content) {
            if(terminal || stopped || Application.getInstance().isClosing()) return null;
            if (OmemoEnvelope.containsOmemo2(original)) return null;
            if(content.isKeyTransportMessage() || original.getFrom()==null || !original.getFrom().asBareJid().equals(content.getSenderDevice().getJid())) return null;
            final TrustState trustState;
            try { trustState=trust.getTrust(content.getSenderDevice(),content.getSendersFingerprint()); }
            catch(StorageSecurityException e) { return null; }
            if(trustState==TrustState.untrusted) return null;
            // Never interpret unauthenticated attachments, references, markup or actions
            // from the cleartext envelope as content authenticated by OMEMO.
            int warning = content.getSenderDevice().getJid().equals(manager.getOwnJid())
                    ? com.xabber.android.R.string.omemo_own_unverified_prefix : com.xabber.android.R.string.omemo_unverified_prefix;
            Message result=OmemoEnvelope.incoming(original,
                    (trustState==TrustState.trusted ? "" : (Application.getInstance().getString(warning)+"\n"))+content.getBody());
            decrypted.put(result, new Decrypted(trustState == TrustState.trusted, envelopeProtocol(original)));
            return result;
        }
    }
}
