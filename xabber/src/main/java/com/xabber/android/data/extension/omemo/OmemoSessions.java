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
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.Stanza;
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
import java.util.List;
import java.util.Map;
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
    private final Map<String, Boolean> required = new HashMap<>();
    private final java.util.Set<String> pendingRequired = new java.util.HashSet<>();
    private static final Map<Message, Boolean> decrypted = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Message, StandardExtensionElement> protectedFileSharing =
            Collections.synchronizedMap(new WeakHashMap<>());
    private EncryptedOmemoStore store;
    private boolean serviceReady;
    private volatile boolean terminal;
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
    public synchronized boolean isRequired(AccountJid account, UserJid user) {
        if (terminal || Application.getInstance().isClosing()) return true;
        var policy = SettingsManager.requiredChatEncryption(account);
        if (policy != SettingsManager.RequiredChatEncryption.chat && !MUCManager.getInstance().hasRoom(account, user)) {
            return policy.requiresOmemo();
        }
        String key = setting(account,user);
        if (required.containsKey(key)) return required.get(key);
        try {
            byte[] value = store().read(key);
            if (value != null && (value.length != 1 || (value[0] != 0 && value[0] != 1))) throw new IOException("Invalid encryption policy");
            boolean result = value != null && value[0] == 1;
            required.put(key,result);
            return result;
        } catch (IOException | StorageSecurityException e) {
            // Corrupt local policy cannot authorize a plaintext downgrade.
            return true;
        }
    }
    public void setRequired(AccountJid account, UserJid user, boolean enabled) throws IOException {
        if (SettingsManager.requiredChatEncryption(account) != SettingsManager.RequiredChatEncryption.chat) {
            throw new IOException("Encryption policy is set by the account");
        }
        if (enabled && OTRManager.getInstance().blocksOmemo(account, user)) {
            throw new IOException("OTR is active or required");
        }
        synchronized (this) {
            String key = setting(account,user);
            store().write(key,new byte[]{(byte) (enabled ? 1 : 0)});
            required.put(key,enabled);
            pendingRequired.remove(key);
        }
        if (enabled) com.xabber.android.service.UploadService.cancelForChat(account,user);
        org.greenrobot.eventbus.EventBus.getDefault().post(new OmemoPolicyChangedEvent(account,user));
    }
    /** Protect messages immediately while the durable preference write is queued. */
    public void beginRequire(AccountJid account,UserJid user) {
        synchronized(this) { required.put(setting(account,user),true);pendingRequired.add(setting(account,user)); }
        com.xabber.android.service.UploadService.cancelForChat(account,user);
        org.greenrobot.eventbus.EventBus.getDefault().post(new OmemoPolicyChangedEvent(account,user));
    }
    private void protectTrustedLiveReply(Session session,Message original,Message plain,CarbonExtension.Direction direction) {
        if (!Boolean.TRUE.equals(decrypted.get(plain))) return;
        try {
            UserJid peer=UserJid.from(direction==CarbonExtension.Direction.sent?original.getTo():original.getFrom()).getBareUserJid();
            if (SettingsManager.requiredChatEncryption(session.item.getAccount()) != SettingsManager.RequiredChatEncryption.chat
                    || OTRManager.getInstance().blocksOmemo(session.item.getAccount(), peer)) return;
            String key=setting(session.item.getAccount(),peer);
            synchronized(this) { if(Boolean.TRUE.equals(required.get(key))&&!pendingRequired.contains(key))return; }
            beginRequire(session.item.getAccount(),peer);
            try { setRequired(session.item.getAccount(),peer,true); }
            catch(IOException | StorageSecurityException e) {
                // The live session remains protected, and new queued messages
                // snapshot that protection even if persistent storage is full.
                Application.getInstance().onError(com.xabber.android.R.string.omemo_storage_error);
            }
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
            Message plain = decryptModern(item.getAccount(), original);
            if (plain == null || session.stopped) return;
            protectTrustedLiveReply(session,original,plain,CarbonExtension.Direction.received);
            Application.getInstance().runOnUiThread(() -> {
                if (!terminal && !session.stopped && !Application.getInstance().isClosing())
                    MessageManager.getInstance().onStanza(item,plain);
            });
        }, stanza -> stanza instanceof Message && OmemoEnvelope.containsOmemo2(stanza));
        manager.addOmemoMessageListener(new OmemoMessageListener() {
            @Override public void onOmemoMessageReceived(Stanza stanza, OmemoMessage.Received content) {
                if (!(stanza instanceof Message) || !MessageTrust.isAcknowledgementFor(item.getAccount().getFullJid(), (Message) stanza)) return;
                Message plain = session.materialize((Message) stanza,content);
                if (plain != null) {
                    protectTrustedLiveReply(session,(Message)stanza,plain,CarbonExtension.Direction.received);
                    Application.getInstance().runOnUiThread(() -> {
                        if (!terminal && !session.stopped && !Application.getInstance().isClosing()) MessageManager.getInstance().onStanza(item,plain);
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
                if (terminal || session.stopped || Application.getInstance().isClosing() || (resumed && session.ready)) return;
                Application.getInstance().runInBackground(() -> {
                    BareJid own = item.getAccount().getFullJid().asBareJid();
                    try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
                        new Omemo2PeerDirectory(connection).publishLocal(backend, own.toString());
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (Exception unavailable) {
                        session.lastError = "OMEMO2 device publication failed.";
                    }
                    try {
                        session.initialize();
                        Application.getInstance().runOnUiThread(() -> {
                            if (terminal || session.stopped || Application.getInstance().isClosing()) return;
                            for (AbstractChat chat : MessageManager.getInstance().getChats(item.getAccount())) chat.sendMessages();
                        });
                    } catch (Exception e) { session.lastError = "OMEMO initialization failed; check server PEP support and reconnect."; }
                });
            }
        });
        connections.put(connection,session);
        accounts.put(accountKey(item.getAccount()),session);
    }
    private synchronized Session session(AccountJid account) throws IOException {
        Session result = accounts.get(accountKey(account));
        if (terminal || Application.getInstance().isClosing() || result == null || result.stopped || !result.connection.isAuthenticated()) throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_connect));
        return result;
    }
    public Message encrypt(AccountJid account, UserJid user, Message plain,
                           SettingsManager.RequiredChatEncryption policy) throws IOException {
        try {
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
                session.manager.requestDeviceListUpdateFor(peer);
                if (!peer.equals(session.manager.getOwnJid())) session.manager.requestDeviceListUpdateFor(session.manager.getOwnJid());
                if (session.manager.getDevicesOf(peer).isEmpty()) throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_no_peer));
                Map<OmemoDevice,OmemoFingerprint> currentIdentities = new HashMap<>();
                java.util.Set<OmemoDevice> active = new java.util.HashSet<>(session.manager.getDevicesOf(peer));
                if (!peer.equals(session.manager.getOwnJid())) active.addAll(session.manager.getDevicesOf(session.manager.getOwnJid()));
                active.remove(session.manager.getOwnDevice());
                for (OmemoDevice device : active) {
                    OmemoFingerprint published=OmemoIdentityResolver.fetch(session.connection,device);
                    OmemoFingerprint stored=cachedFingerprint(session,device);
                    if(stored!=null && !stored.equals(published)) {
                        session.trust.setTrust(device,stored,TrustState.untrusted);
                        session.trust.setTrust(device,published,TrustState.undecided);
                        throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_changed));
                    }
                    currentIdentities.put(device,published);
                }
                OmemoMessage.Sent content = session.manager.encrypt(peer,plain.getBody());
                // Reject partial encryptions, including explicitly untrusted active devices.
                // The user must verify/remove stale devices at their origin, never silently omit them.
                if (content.isMissingRecipients()) throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_partial));
                if (content.getIntendedDevices().isEmpty()) throw new IOException(Application.getInstance().getString(com.xabber.android.R.string.omemo_send_no_target));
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
    /** Authenticated file keys stay out of stanzas that can be serialized into local history. */
    public static StandardExtensionElement getProtectedFileSharing(Message message) {
        return protectedFileSharing.get(message);
    }
    /** Only call after the MAM carrier and archive identity have been authenticated. */
    public Message decryptArchived(AccountJid account, Message message) {
        if (!containsEncrypted(message)) return message;
        if (account == null) return null;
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
            var file = parseProtectedFileSharing(content.getFileSharingXML());
            if (content.getBody().isEmpty() && file == null) return null;
            Message result = OmemoEnvelope.incoming(original, content.getBody());
            if (file != null) protectedFileSharing.put(result, file);
            decrypted.put(result,true);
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
        var policy = SettingsManager.requiredChatEncryption(account);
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
        Session session = session(account);
        int target = device.address.getDeviceId();
        if (device.modernKey != null) {
            new Omemo2PeerDirectory(session.connection).removeOwnDevice(
                    own.toString(), target, localModernDeviceId(account));
            return;
        }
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

    private List<Device> modernDevices(AccountJid account, BareJid peer) throws Exception {
        BareJid own = account.getFullJid().asBareJid();
        Omemo2PeerDirectory directory = new Omemo2PeerDirectory(session(account).connection);
        List<Device> result = new ArrayList<>();
        try (Omemo2StateBackend backend = new Omemo2StateBackend(Application.getInstance(), own)) {
            omemo2.DeviceList list = omemo2.Omemo2.parseDeviceList(directory.deviceListXML(peer.toString()));
            long localDeviceId = own.equals(peer)
                    ? omemo2.Omemo2.localBundle(backend, own.toString()).getDeviceID() : -1;
            for (int i = 0; i < list.count(); i++) {
                long id = list.id(i);
                if (id == localDeviceId) continue;
                byte[] key = omemo2.Omemo2.peerIdentityKey(directory, peer.toString(), id);
                String decision = omemo2.Omemo2.peerTrust(backend, own.toString(), peer.toString(), id, key);
                boolean changed = "changed".equals(decision);
                result.add(new Device(new OmemoDevice(peer, (int) id), new OmemoFingerprint(fingerprintHex(key)),
                        changed ? TrustState.undecided : TrustState.valueOf(decision), changed, key));
            }
        }
        return result;
    }

    public Snapshot devices(AccountJid account, UserJid user) throws Exception {
        Session session = session(account); session.initialize();
        List<Device> devices = new ArrayList<>();
        synchronized (session.manager) {
            BareJid peer = user.getJid().asBareJid();
            session.manager.requestDeviceListUpdateFor(peer);
            session.manager.requestDeviceListUpdateFor(session.manager.getOwnJid());
            addDevices(session,peer,devices);
            if (!peer.equals(session.manager.getOwnJid())) addDevices(session,session.manager.getOwnJid(),devices);
            return new Snapshot(session.manager.getDeviceId(),session.manager.getOwnFingerprint().toString(),devices);
        }
    }
    private static OmemoFingerprint cachedFingerprint(Session session,OmemoDevice device) throws Exception {
        try { return INSTANCE.store().getFingerprint(session.manager.getOwnDevice(),device); }
        catch (org.jivesoftware.smackx.omemo.exceptions.NoIdentityKeyException missing) { return null; }
    }
    private static void addDevices(Session session, BareJid jid, List<Device> target) throws Exception {
        for (OmemoDevice device : session.manager.getDevicesOf(jid)) {
            if (device.equals(session.manager.getOwnDevice())) continue;
            OmemoFingerprint published=OmemoIdentityResolver.fetch(session.connection,device);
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
    public static final class Snapshot {
        public final int deviceId; public final String fingerprint; public final List<Device> devices;
        Snapshot(int deviceId,String fingerprint,List<Device> devices) { this.deviceId=deviceId; this.fingerprint=fingerprint; this.devices=Collections.unmodifiableList(devices); }
    }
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
        for(Session session:sessions) synchronized(session.manager) { session.manager.stopStanzaAndPEPListeners(); session.ready=false; }
        Omemo2StateBackend.wipe(Application.getInstance());
        if(existing!=null) existing.wipe();
        else new EncryptedOmemoStore(Application.getInstance()).wipe();
        synchronized(this) { connections.clear();accounts.clear();required.clear();pendingRequired.clear();decrypted.clear();protectedFileSharing.clear(); }
    }

    private final class Session {
        final ConnectionItem item; final XMPPConnection connection; final OmemoManager manager; volatile boolean ready; volatile boolean stopped; volatile String lastError;
        final OmemoTrustCallback trust;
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
        void initialize() throws Exception {
            synchronized(manager) {
                if(terminal || stopped || Application.getInstance().isClosing()) throw new IOException("OMEMO is closing");
                if(ready) return;
                manager.initialize();
                store().markInitialized(manager.getOwnDevice());
                ready=true; lastError=null;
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
            decrypted.put(result,trustState==TrustState.trusted);
            return result;
        }
    }
}
