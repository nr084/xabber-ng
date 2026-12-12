/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.jxmpp.jid.EntityBareJid;

final class MonoclesPqSessionStore {
    private static final int VERSION = 2;
    private static final int MAX_DEVICES = 128;
    private static final int MAX_SESSION_BYTES = 1024 * 1024;

    private MonoclesPqSessionStore() {}

    static Map<Integer, MonoclesPqReceive.Session> load(EncryptedOmemoStore store,
            EntityBareJid account, EntityBareJid peer, int localDevice) throws Exception {
        var sessions = new HashMap<Integer, MonoclesPqReceive.Session>();
        byte[] record = store.read(path(account, peer, localDevice));
        if (record == null) return sessions;
        try (var input = new DataInputStream(new ByteArrayInputStream(record))) {
            int version = input.readInt();
            if (version == 1) return sessions;
            if (version != VERSION) throw new IOException("Unknown Monocles PQ session version");
            int count = input.readInt();
            if (count < 0 || count > MAX_DEVICES) throw new IOException("Invalid Monocles PQ device count");
            for (int i = 0; i < count; i++) {
                int device = input.readInt();
                int size = input.readInt();
                if (device <= 0 || size <= 0 || size > MAX_SESSION_BYTES || size > input.available()
                        || sessions.containsKey(device)) throw new IOException("Invalid Monocles PQ session record");
                byte[] snapshot = new byte[size];
                input.readFully(snapshot);
                var address = new MonoclesPqReceive.Address(account, peer, localDevice, device);
                sessions.put(device, new MonoclesPqReceive.Session(address, snapshot));
            }
            if (input.read() != -1) throw new IOException("Unexpected bytes in Monocles PQ session record");
            return sessions;
        } finally {
            Arrays.fill(record, (byte) 0);
        }
    }

    static void save(EncryptedOmemoStore store, EntityBareJid account, EntityBareJid peer, int localDevice,
            Map<Integer, MonoclesPqReceive.Session> sessions) throws Exception {
        if (sessions.size() > MAX_DEVICES) throw new IOException("Too many Monocles PQ devices");
        try (var bytes = new SessionBuffer(); var output = new DataOutputStream(bytes)) {
            output.writeInt(VERSION);
            output.writeInt(sessions.size());
            for (var entry : sessions.entrySet()) {
                int device = entry.getKey();
                var session = entry.getValue();
                if (device <= 0 || !session.address().equals(
                        new MonoclesPqReceive.Address(account, peer, localDevice, device))) {
                    throw new IOException("Mismatched Monocles PQ session address");
                }
                byte[] snapshot = session.ratchet();
                if (snapshot.length == 0 || snapshot.length > MAX_SESSION_BYTES) {
                    throw new IOException("Invalid Monocles PQ session size");
                }
                output.writeInt(device);
                output.writeInt(snapshot.length);
                output.write(snapshot);
            }
            byte[] record = bytes.toByteArray();
            try {
                store.write(path(account, peer, localDevice), record);
            } finally {
                Arrays.fill(record, (byte) 0);
            }
        }
    }

    private static String path(EntityBareJid account, EntityBareJid peer, int device) {
        return "monocles-pq/sessions/" + encode(account) + "/" + device + "/" + encode(peer);
    }

    private static String encode(EntityBareJid jid) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(jid.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static final class SessionBuffer extends ByteArrayOutputStream {
        @Override public void close() {
            Arrays.fill(buf, (byte) 0);
            reset();
        }
    }
}
