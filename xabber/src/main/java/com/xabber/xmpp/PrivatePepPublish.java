package com.xabber.xmpp;

import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.pubsub.packet.PubSub;
import org.jivesoftware.smackx.pubsub.packet.PubSubNamespace;
import org.jxmpp.jid.BareJid;

public final class PrivatePepPublish {
    private static final String DATA = "jabber:x:data";

    private PrivatePepPublish() {}

    public static PubSub request(BareJid owner, String node, String id, StandardExtensionElement payload) {
        PubSub request = new PubSub(owner, IQ.Type.set, PubSubNamespace.basic);
        String pubsub = PubSubNamespace.basic.getXmlns();
        request.addExtension(StandardExtensionElement.builder("publish", pubsub).addAttribute("node", node)
                .addElement(StandardExtensionElement.builder("item", pubsub)
                        .addAttribute("id", id).addElement(payload).build()).build());
        var form = StandardExtensionElement.builder("x", DATA).addAttribute("type", "submit")
                .addElement(field("FORM_TYPE", pubsub + "#publish-options", true))
                .addElement(field("pubsub#persist_items", "true", false))
                .addElement(field("pubsub#max_items", "max", false))
                .addElement(field("pubsub#send_last_published_item", "never", false))
                .addElement(field("pubsub#access_model", "whitelist", false));
        request.addExtension(StandardExtensionElement.builder("publish-options", pubsub).addElement(form.build()).build());
        return request;
    }

    private static StandardExtensionElement field(String name, String value, boolean hidden) {
        var field = StandardExtensionElement.builder("field", DATA).addAttribute("var", name);
        if (hidden) field.addAttribute("type", "hidden");
        return field.addElement(StandardExtensionElement.builder("value", DATA).setText(value).build()).build();
    }
}
