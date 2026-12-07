/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.util.Base64;
import java.util.List;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.whispersystems.curve25519.Curve25519;

final class MonoclesPqLocalBundle {
    private MonoclesPqLocalBundle() {}

    record EcKey(int id, byte[] publicKey) {}

    static StandardExtensionElement create(MonoclesPqLocalKeys.EcIdentity identity, MLDSAPrivateKeyParameters pqIdentity,
            EcKey signed, List<EcKey> ecOneTime, MonoclesPqBundleTranscript.KemKey lastResort,
            List<MonoclesPqBundleTranscript.KemKey> kemOneTime) throws IOException {
        var curve = Curve25519.getInstance(Curve25519.JAVA);
        byte[] privateKey = identity.privateKey();
        byte[] pqPublic = pqIdentity.getPublicKey();
        byte[] taggedSigned = tagged(signed.publicKey());
        byte[] binding = MonoclesPqBundleTranscript.kemBinding(lastResort, kemOneTime);
        byte[] transcript = MonoclesPqBundleTranscript.encode(tagged(identity.publicKey()), pqPublic,
                signed.id(), taggedSigned, binding);
        var bundle = field("bundle").addAttribute("rev", "4")
                .addElement(encoded("ik", identity.publicKey()).build())
                .addElement(encoded("spk", signed.publicKey()).addAttribute("id", number(signed.id())).build())
                .addElement(encoded("spks", curve.calculateSignature(privateKey, taggedSigned)).build())
                .addElement(encoded("kem-spk", lastResort.publicKey()).addAttribute("id", number(lastResort.id())).build())
                .addElement(encoded("kem-spks", curve.calculateSignature(privateKey, lastResort.publicKey())).build())
                .addElement(encoded("pq-ik", pqPublic).addAttribute("type", "ML-DSA-87").build())
                .addElement(encoded("pq-sig", MonoclesPqBundleTranscript.signPq(transcript, pqIdentity)).build())
                .addElement(encoded("ik-sig", curve.calculateSignature(privateKey, transcript)).build());
        if (!ecOneTime.isEmpty()) {
            var keys = field("prekeys");
            for (var key : ecOneTime) {
                keys.addElement(encoded("pk", key.publicKey()).addAttribute("id", number(key.id())).build());
            }
            bundle.addElement(keys.build());
        }
        if (!kemOneTime.isEmpty()) {
            var keys = field("kem-prekeys");
            for (var key : kemOneTime) {
                var signature = curve.calculateSignature(privateKey, key.publicKey());
                keys.addElement(encoded("kem-pk", key.publicKey()).addAttribute("id", number(key.id()))
                        .addAttribute("sig", Base64.getEncoder().encodeToString(signature)).build());
            }
            bundle.addElement(keys.build());
        }
        return bundle.build();
    }

    private static byte[] tagged(byte[] raw) {
        byte[] tagged = new byte[33];
        tagged[0] = 5;
        System.arraycopy(raw, 0, tagged, 1, 32);
        return tagged;
    }

    private static StandardExtensionElement.Builder field(String name) {
        return StandardExtensionElement.builder(name, MonoclesPqDeviceList.NAMESPACE);
    }

    private static StandardExtensionElement.Builder encoded(String name, byte[] value) {
        return field(name).setText(Base64.getEncoder().encodeToString(value));
    }

    private static String number(int id) {
        return Integer.toUnsignedString(id);
    }
}
