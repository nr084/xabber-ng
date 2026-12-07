/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Base64;
import com.xabber.android.data.security.KeystoreCipher;
import com.xabber.android.data.security.DurableFiles;
import com.xabber.android.data.security.SealedData;
import com.xabber.android.data.security.StorageSecurityException;
import org.jivesoftware.smackx.omemo.OmemoStore;
import org.jivesoftware.smackx.omemo.exceptions.CorruptedOmemoKeyException;
import org.jivesoftware.smackx.omemo.internal.OmemoCachedDeviceList;
import org.jivesoftware.smackx.omemo.internal.OmemoDevice;
import org.jivesoftware.smackx.omemo.signal.SignalOmemoKeyUtil;
import org.jivesoftware.smackx.omemo.util.OmemoKeyUtil;
import org.jxmpp.jid.BareJid;
import org.whispersystems.libsignal.IdentityKey;
import org.whispersystems.libsignal.IdentityKeyPair;
import org.whispersystems.libsignal.SessionCipher;
import org.whispersystems.libsignal.SignalProtocolAddress;
import org.whispersystems.libsignal.ecc.ECPublicKey;
import org.whispersystems.libsignal.state.PreKeyBundle;
import org.whispersystems.libsignal.state.PreKeyRecord;
import org.whispersystems.libsignal.state.SessionRecord;
import org.whispersystems.libsignal.state.SignedPreKeyRecord;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Persistent Signal records encrypted by AndroidKeyStore and committed atomically.
 * Account, local device and record path are authenticated as AAD. Missing or
 * corrupted keys fail closed; this store never substitutes new keys for unreadable data.
 */
public final class EncryptedOmemoStore extends OmemoStore<IdentityKeyPair, IdentityKey,
        PreKeyRecord, SignedPreKeyRecord, SessionRecord, SignalProtocolAddress,
        ECPublicKey, PreKeyBundle, SessionCipher> {
    private final File base;
    private boolean closed;
    private final SignalOmemoKeyUtil util = new SignalOmemoKeyUtil();

    public EncryptedOmemoStore(Context context) {
        base = new File(context.getNoBackupFilesDir(), "omemo-v1");
        ensureDirectory(base);
    }

    private static String encoded(String value) {
        return Base64.encodeToString(value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
    }
    private static String identityIndex(OmemoDevice d) { return "identity-index/" + encoded(d.getJid().toString()) + "/" + d.getDeviceId(); }
    private static String own(OmemoDevice d) { return encoded(d.getJid().toString()) + "/" + d.getDeviceId() + "/"; }
    private static String contact(OmemoDevice own, BareJid peer) { return own(own) + "peer/" + encoded(peer.toString()) + "/"; }
    private static String peer(OmemoDevice own, OmemoDevice peer) { return contact(own, peer.getJid()) + peer.getDeviceId() + "/"; }
    private File file(String key) { return new File(base, key); }
    private boolean exists(String key) { return file(key).isFile() || new File(file(key).getPath() + ".bak").isFile(); }

    synchronized byte[] read(String key) throws IOException {
        if (closed) throw new IOException("OMEMO storage is closed");
        if (!exists(key)) return null;
        AtomicFile atomic = new AtomicFile(file(key));
        try (FileInputStream input = atomic.openRead(); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int n;
            while ((n = input.read(buffer)) != -1) {
                if (data.size() + n > SealedData.MAX_CIPHERTEXT_BYTES + 64) throw new IOException("OMEMO record exceeds size limit");
                data.write(buffer, 0, n);
            }
            return KeystoreCipher.open(data.toByteArray(), "omemo:" + key);
        } catch (StorageSecurityException e) {
            throw new IOException("OMEMO record authentication failed; original data was preserved", e);
        }
    }

    synchronized void write(String key, byte[] value) throws IOException {
        if (closed) throw new IOException("OMEMO storage is closed");
        File destination = file(key);
        try { ensureDirectory(destination.getParentFile()); }
        catch (StorageSecurityException e) { throw new IOException("Cannot create durable OMEMO storage",e); }
        byte[] encrypted;
        try {
            // Realm initialization creates the key before accounts are connected.
            encrypted = KeystoreCipher.seal(value, "omemo:" + key);
        } catch (StorageSecurityException e) {
            throw new IOException("OMEMO encryption is unavailable", e);
        }
        AtomicFile atomic = new AtomicFile(destination);
        FileOutputStream output = null;
        try {
            output = atomic.startWrite();
            output.write(encrypted);
            output.getFD().sync();
            atomic.finishWrite(output);
            output = null;
            DurableFiles.syncDirectory(destination.getParentFile());
            // AtomicFile may only log a failed rename. Ratchet/trust state is
            // committed only after exact read-back, before any stanza is sent.
            try (FileInputStream persisted = atomic.openRead()) {
                byte[] observed = new byte[encrypted.length + 1];
                int total = 0, count;
                while (total < observed.length && (count = persisted.read(observed,total,observed.length-total)) > 0) total += count;
                if (total != encrypted.length || !java.security.MessageDigest.isEqual(encrypted,Arrays.copyOf(observed,total)))
                    throw new IOException("OMEMO persistence verification failed");
            }
        } catch (IOException | StorageSecurityException e) {
            if (output != null) atomic.failWrite(output);
            throw new IOException("Cannot commit encrypted OMEMO state",e);
        }
    }

    synchronized boolean hasMonoclesDevicePin(BareJid account, BareJid peer, int device,
            MonoclesPqBundle.VerifiedIdentity identity) throws IOException {
        byte[] pinned = read(monoclesDevicePin(account, peer, device));
        return pinned != null && java.security.MessageDigest.isEqual(pinned,
                MonoclesPqBundleTranscript.hybridFingerprint(identity.classical(), identity.postQuantum()));
    }

    synchronized void pinMonoclesDevice(BareJid account, BareJid peer, int device,
            MonoclesPqBundle.VerifiedIdentity identity) throws IOException {
        write(monoclesDevicePin(account, peer, device),
                MonoclesPqBundleTranscript.hybridFingerprint(identity.classical(), identity.postQuantum()));
    }

    private static String monoclesDevicePin(BareJid account, BareJid peer, int device) {
        return "monocles-pq/device-pins/" + encoded(account.toString()) + "/" + encoded(peer.toString()) + "/" + device;
    }

    private synchronized void delete(String key) {
        if (closed) throw new StorageSecurityException("OMEMO storage is closed");
        File destination=file(key);
        new AtomicFile(destination).delete();
        if (exists(key) || new File(destination.getPath()+".new").exists()) throw new StorageSecurityException("Cannot remove OMEMO key record");
        if (destination.getParentFile().exists()) DurableFiles.syncDirectory(destination.getParentFile());
    }
    private static void ensureDirectory(File directory) {
        if (directory.isDirectory()) return;
        File parent=directory.getParentFile();
        if(parent==null) throw new StorageSecurityException("Invalid OMEMO storage directory");
        ensureDirectory(parent);
        if(!directory.mkdir() && !directory.isDirectory()) throw new StorageSecurityException("Cannot open OMEMO storage");
        DurableFiles.syncDirectory(parent);
    }
    private TreeSet<Integer> ids(String directory) {
        TreeSet<Integer> ids = new TreeSet<>(); File[] children = file(directory).listFiles();
        if (children != null) for (File child : children) {
            String name = child.getName();
            if (name.endsWith(".bak")) name = name.substring(0, name.length() - 4);
            try { int id = Integer.parseInt(name); if (id > 0) ids.add(id); } catch (NumberFormatException ignored) { }
        }
        return ids;
    }
    private void number(String key, long value) throws IOException { write(key, ByteBuffer.allocate(8).putLong(value).array()); }
    private Long number(String key) throws IOException {
        byte[] data = read(key); if (data == null) return null;
        if (data.length != 8) throw new IOException("Invalid OMEMO counter");
        return ByteBuffer.wrap(data).getLong();
    }
    private Date date(String key) throws IOException { Long value = number(key); return value == null ? null : new Date(value); }
    private static void writeSet(DataOutputStream out, Set<Integer> values) throws IOException {
        if (values.size() > 4096) throw new IOException("Too many OMEMO devices");
        out.writeInt(values.size()); for (int id : new TreeSet<>(values)) out.writeInt(id);
    }
    private static Set<Integer> readSet(DataInputStream in) throws IOException {
        int count = in.readInt(); if (count < 0 || count > 4096) throw new IOException("Invalid OMEMO device count");
        Set<Integer> values = new HashSet<>();
        for (int i = 0; i < count; i++) { int id = in.readInt(); if (id < 1) throw new IOException("Invalid OMEMO device id"); values.add(id); }
        return values;
    }

    synchronized void markInitialized(OmemoDevice d) throws IOException { write(own(d) + "initialized", new byte[]{1}); }

    @Override public synchronized SortedSet<Integer> localDeviceIdsOf(BareJid user) {
        String account = encoded(user.toString());
        TreeSet<Integer> result = ids(account);
        // The independent index survives loss of the complete device directory.
        // Its existence must also prevent allocation of a replacement identity
        // when the settings record is lost at the same time.
        result.addAll(ids("identity-index/" + account));
        return result;
    }
    @Override public IdentityKeyPair loadOmemoIdentityKeyPair(OmemoDevice d) throws CorruptedOmemoKeyException, IOException {
        byte[] bytes = read(own(d) + "identity");
        if (bytes == null && (read(identityIndex(d)) != null || read(own(d) + "initialized") != null)) throw new IOException("OMEMO identity key is missing; refusing silent key replacement");
        if (bytes != null && read(identityIndex(d)) == null) write(identityIndex(d),new byte[]{1});
        return bytes == null ? null : util.identityKeyPairFromBytes(bytes);
    }
    @Override public void storeOmemoIdentityKeyPair(OmemoDevice d, IdentityKeyPair key) throws IOException {
        // The independent index survives loss of the entire per-device key directory.
        // If a first write fails after this marker, fail closed instead of silently
        // generating another identity under an already allocated device id.
        write(identityIndex(d),new byte[]{1});
        write(own(d) + "identity", util.identityKeyPairToBytes(key));
        markInitialized(d);
    }
    @Override public void removeOmemoIdentityKeyPair(OmemoDevice d) { delete(own(d) + "identity"); }
    @Override public IdentityKey loadOmemoIdentityKey(OmemoDevice d, OmemoDevice p) throws CorruptedOmemoKeyException, IOException {
        byte[] bytes = read(peer(d,p) + "identity"); return bytes == null ? null : util.identityKeyFromBytes(bytes);
    }
    @Override public void storeOmemoIdentityKey(OmemoDevice d, OmemoDevice p, IdentityKey key) throws IOException { write(peer(d,p) + "identity", util.identityKeyToBytes(key)); }
    @Override public void removeOmemoIdentityKey(OmemoDevice d, OmemoDevice p) { delete(peer(d,p) + "identity"); }
    @Override public void storeOmemoMessageCounter(OmemoDevice d, OmemoDevice p, int counter) throws IOException { number(peer(d,p) + "counter", counter); }
    @Override public int loadOmemoMessageCounter(OmemoDevice d, OmemoDevice p) throws IOException { Long n = number(peer(d,p) + "counter"); return n == null ? 0 : Math.toIntExact(n); }
    @Override public void setDateOfLastReceivedMessage(OmemoDevice d, OmemoDevice p, Date date) throws IOException { number(peer(d,p) + "received", date.getTime()); }
    @Override public Date getDateOfLastReceivedMessage(OmemoDevice d, OmemoDevice p) throws IOException { return date(peer(d,p) + "received"); }
    @Override public void setDateOfLastDeviceIdPublication(OmemoDevice d, OmemoDevice p, Date date) throws IOException { number(peer(d,p) + "published", date.getTime()); }
    @Override public Date getDateOfLastDeviceIdPublication(OmemoDevice d, OmemoDevice p) throws IOException { return date(peer(d,p) + "published"); }
    @Override public void setDateOfLastSignedPreKeyRenewal(OmemoDevice d, Date date) throws IOException { number(own(d) + "renewed", date.getTime()); }
    @Override public Date getDateOfLastSignedPreKeyRenewal(OmemoDevice d) throws IOException { return date(own(d) + "renewed"); }
    @Override public PreKeyRecord loadOmemoPreKey(OmemoDevice d, int id) throws IOException { byte[] b = read(own(d) + "pre/" + id); return b == null ? null : util.preKeyFromBytes(b); }
    @Override public void storeOmemoPreKey(OmemoDevice d, int id, PreKeyRecord key) throws IOException { write(own(d) + "pre/" + id, util.preKeyToBytes(key)); }
    @Override public void removeOmemoPreKey(OmemoDevice d, int id) { delete(own(d) + "pre/" + id); }
    @Override public TreeMap<Integer, PreKeyRecord> loadOmemoPreKeys(OmemoDevice d) throws IOException {
        TreeMap<Integer, PreKeyRecord> keys = new TreeMap<>(); for (int id : ids(own(d) + "pre")) keys.put(id, loadOmemoPreKey(d,id)); return keys;
    }
    @Override public SignedPreKeyRecord loadOmemoSignedPreKey(OmemoDevice d, int id) throws IOException { byte[] b = read(own(d) + "signed/" + id); return b == null ? null : util.signedPreKeyFromBytes(b); }
    @Override public TreeMap<Integer, SignedPreKeyRecord> loadOmemoSignedPreKeys(OmemoDevice d) throws IOException {
        TreeMap<Integer, SignedPreKeyRecord> keys = new TreeMap<>(); for (int id : ids(own(d) + "signed")) keys.put(id, loadOmemoSignedPreKey(d,id)); return keys;
    }
    @Override public void storeOmemoSignedPreKey(OmemoDevice d, int id, SignedPreKeyRecord key) throws IOException { write(own(d) + "signed/" + id, util.signedPreKeyToBytes(key)); }
    @Override public void removeOmemoSignedPreKey(OmemoDevice d, int id) { delete(own(d) + "signed/" + id); }
    @Override public SessionRecord loadRawSession(OmemoDevice d, OmemoDevice p) throws IOException { byte[] b = read(peer(d,p) + "session"); return b == null ? null : util.rawSessionFromBytes(b); }
    @Override public HashMap<Integer, SessionRecord> loadAllRawSessionsOf(OmemoDevice d, BareJid contact) throws IOException {
        HashMap<Integer, SessionRecord> sessions = new HashMap<>();
        for (int id : ids(contact(d,contact))) { SessionRecord record = loadRawSession(d,new OmemoDevice(contact,id)); if (record != null) sessions.put(id,record); }
        return sessions;
    }
    @Override public void storeRawSession(OmemoDevice d, OmemoDevice p, SessionRecord session) throws IOException { write(peer(d,p) + "session", util.rawSessionToBytes(session)); }
    @Override public void removeRawSession(OmemoDevice d, OmemoDevice p) { delete(peer(d,p) + "session"); }
    @Override public void removeAllRawSessionsOf(OmemoDevice d, BareJid contact) { for (int id : ids(contact(d,contact))) removeRawSession(d,new OmemoDevice(contact,id)); }
    @Override public boolean containsRawSession(OmemoDevice d, OmemoDevice p) { return exists(peer(d,p) + "session"); }
    @Override public OmemoCachedDeviceList loadCachedDeviceList(OmemoDevice d, BareJid contact) throws IOException {
        byte[] bytes = read(contact(d,contact) + "devices"); if (bytes == null) return new OmemoCachedDeviceList();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            OmemoCachedDeviceList result = new OmemoCachedDeviceList(readSet(in),readSet(in));
            if (in.available() != 0) throw new IOException("Trailing OMEMO device metadata"); return result;
        }
    }
    @Override public void storeCachedDeviceList(OmemoDevice d, BareJid contact, OmemoCachedDeviceList devices) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) { writeSet(out,devices.getActiveDevices()); writeSet(out,devices.getInactiveDevices()); }
        write(contact(d,contact) + "devices",bytes.toByteArray());
    }
    @Override public void purgeOwnDeviceKeys(OmemoDevice d) { deleteTree(file(own(d))); }
    synchronized void wipe() { closed=true; deleteTree(base); DurableFiles.syncDirectory(base.getParentFile()); }
    private static void deleteTree(File directory) {
        File[] children = directory.listFiles(); if (children != null) for (File child : children) deleteTree(child);
        if (directory.exists() && !directory.delete()) throw new StorageSecurityException("Cannot remove OMEMO device keys");
    }
    @Override public OmemoKeyUtil<IdentityKeyPair, IdentityKey, PreKeyRecord, SignedPreKeyRecord,
            SessionRecord, ECPublicKey, PreKeyBundle> keyUtil() { return util; }
}
