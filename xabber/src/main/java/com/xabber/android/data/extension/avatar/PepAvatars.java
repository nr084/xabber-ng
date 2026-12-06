package com.xabber.android.data.extension.avatar;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import com.xabber.android.data.Application;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.roster.RosterManager;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.disco.ServiceDiscoveryManager;
import org.jivesoftware.smackx.pep.PepManager;
import org.jivesoftware.smackx.pubsub.Item;
import org.jivesoftware.smackx.pubsub.ItemsExtension;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jivesoftware.smackx.pubsub.PubSubManager;
import org.jxmpp.jid.EntityBareJid;

import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.util.List;

/** XEP-0084 PNG avatars over the account server's PEP service. */
public final class PepAvatars {
    private static final String METADATA = "urn:xmpp:avatar:metadata";
    private static final String DATA = "urn:xmpp:avatar:data";
    private static final int MAX_BYTES = 512 * 1024;
    private static final int MAX_EDGE = 4096;
    private static final int PUBLISH_EDGE = 192;

    private PepAvatars() {}

    public static void register(AccountJid account, XMPPConnection connection) {
        ServiceDiscoveryManager.getInstanceFor(connection).addFeature(METADATA + "+notify");
        PepManager.getInstanceFor(connection).addPepListener((from, event, stanza) -> {
            if (!(event.getEvent() instanceof ItemsExtension items) || !METADATA.equals(items.getNode())) return;
            for (var entry : items.getItems()) {
                if (entry instanceof Item item) {
                    Application.getInstance().runInBackground(() -> receive(account, connection, from, item));
                }
            }
        });
    }

    public static void restore(AccountJid account, XMPPConnection connection) {
        Application.getInstance().runInBackground(() -> {
            EntityBareJid owner = account.getFullJid().asEntityBareJidIfPossible();
            if (owner == null || !connection.isAuthenticated()) return;
            try {
                List<Item> items = PubSubManager.getInstanceFor(connection, owner).getLeafNode(METADATA).getItems(1);
                for (Item item : items) receive(account, connection, owner, item);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception unavailable) {
                // Older servers may not have an avatar metadata node.
            }
        });
    }

    private static void receive(AccountJid account, XMPPConnection connection, EntityBareJid owner, Item item) {
        if (owner != null && !owner.equals(account.getFullJid().asBareJid())
                && org.jivesoftware.smack.roster.Roster.getInstanceFor(connection).getEntry(owner) == null) return;
        if (owner == null || !connection.isAuthenticated()) return;
        try {
            var metadata = payload(item, "metadata", METADATA);
            if (metadata == null) return;
            if (metadata.getElements().isEmpty()) {
                apply(account, connection, owner, AvatarManager.EMPTY_HASH, null);
                return;
            }
            for (var info : metadata.getElements("info", METADATA)) {
                if (!"image/png".equals(info.getAttributeValue("type"))
                        || info.getAttributeValue("url") != null) continue;
                String id = info.getAttributeValue("id");
                if (id == null || !id.matches("[0-9a-f]{40}")) continue;
                int bytes = Integer.parseInt(info.getAttributeValue("bytes"));
                if (bytes <= 0 || bytes > MAX_BYTES) continue;
                if (AvatarManager.getInstance().isCurrentPepAvatar(owner, id)) return;
                List<Item> data = PubSubManager.getInstanceFor(connection, owner)
                        .getLeafNode(DATA).getItems(List.of(id));
                for (Item candidate : data) {
                    if (!id.equals(candidate.getId())) continue;
                    var image = payload(candidate, "data", DATA);
                    if (image == null || image.getText() == null
                            || image.getText().length() > MAX_BYTES * 2) continue;
                    byte[] png = Base64.decode(image.getText(), Base64.DEFAULT);
                    if (png.length == bytes && id.equals(hash(png)) && isPng(png)) {
                        apply(account, connection, owner, id, png);
                        return;
                    }
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception unavailable) {
            // Keep the last working avatar when metadata or data cannot be retrieved.
        }
    }

    private static StandardExtensionElement payload(Item item, String name, String namespace) throws Exception {
        if (!(item instanceof PayloadItem<?> value)) return null;
        var element = value.getPayload();
        if (element == null || !name.equals(element.getElementName()) || !namespace.equals(element.getNamespace())) return null;
        if (element instanceof StandardExtensionElement standard) return standard;
        var parser = PacketParserUtils.getParserFor(element.toXML().toString());
        return StandardExtensionElementProvider.INSTANCE.parse(parser, parser.getDepth(), XmlEnvironment.EMPTY);
    }

    private static boolean isPng(byte[] bytes) {
        var options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        return "image/png".equals(options.outMimeType) && options.outWidth > 0 && options.outHeight > 0
                && options.outWidth <= MAX_EDGE && options.outHeight <= MAX_EDGE;
    }

    private static void apply(AccountJid account, XMPPConnection connection, EntityBareJid owner, String hash, byte[] png) {
        Application.getInstance().runOnUiThread(() -> {
            if (!connection.isAuthenticated()) return;
            AvatarManager.getInstance().onPepAvatarReceived(owner, hash, png);
            try {
                RosterManager.onContactChanged(account, UserJid.from(owner));
            } catch (UserJid.UserJidCreateException ignored) {
                // The PEP sender must be an entity bare JID.
            }
        });
    }

    public static boolean publish(AccountJid account, XMPPConnection connection, byte[] avatar) {
        EntityBareJid owner = account.getFullJid().asEntityBareJidIfPossible();
        if (owner == null) return false;
        var pep = PepManager.getInstanceFor(connection);
        try {
            if (!pep.isSupported()) return false;
            var metadata = StandardExtensionElement.builder("metadata", METADATA);
            if (avatar == null || avatar.length == 0) {
                pep.publish(METADATA, new PayloadItem<>("current", metadata.build()));
                apply(account, connection, owner, AvatarManager.EMPTY_HASH, null);
                return true;
            }
            Bitmap image = BitmapFactory.decodeByteArray(avatar, 0, avatar.length);
            if (image == null) return false;
            int edge = Math.max(image.getWidth(), image.getHeight());
            if (edge > PUBLISH_EDGE) {
                Bitmap scaled = Bitmap.createScaledBitmap(image,
                        Math.max(1, image.getWidth() * PUBLISH_EDGE / edge),
                        Math.max(1, image.getHeight() * PUBLISH_EDGE / edge), true);
                if (image != scaled) image.recycle();
                image = scaled;
            }
            int width = image.getWidth();
            int height = image.getHeight();
            var out = new ByteArrayOutputStream();
            boolean encoded = image.compress(Bitmap.CompressFormat.PNG, 100, out);
            image.recycle();
            if (!encoded) return false;
            byte[] png = out.toByteArray();
            if (png.length > MAX_BYTES) return false;
            String id = hash(png);
            var data = StandardExtensionElement.builder("data", DATA)
                    .setText(Base64.encodeToString(png, Base64.NO_WRAP)).build();
            pep.publish(DATA, new PayloadItem<>(id, data));
            metadata.addElement(StandardExtensionElement.builder("info", METADATA)
                    .addAttribute("id", id).addAttribute("type", "image/png")
                    .addAttribute("bytes", Integer.toString(png.length))
                    .addAttribute("width", Integer.toString(width))
                    .addAttribute("height", Integer.toString(height)).build());
            pep.publish(METADATA, new PayloadItem<>(id, metadata.build()));
            apply(account, connection, owner, id, png);
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception unavailable) {
            // vCard publication is still available on servers without a usable PEP service.
        }
        return false;
    }

    private static String hash(byte[] png) throws Exception {
        return org.jivesoftware.smack.util.StringUtils.encodeHex(MessageDigest.getInstance("SHA-1").digest(png));
    }
}
