package com.xabber.android.data.extension.muc;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.provider.IQProvider;
import org.jivesoftware.smack.provider.ProviderManager;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.Jid;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.stringprep.XmppStringprepException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class ChannelSearch {
    static final String NS = "urn:xmpp:channel-search:0:search";
    private static final String FORM = "jabber:x:data";
    private static final String RSM = "http://jabber.org/protocol/rsm";

    private ChannelSearch() {}

    public record Room(EntityBareJid address, String name, String description) {}
    public record Page(List<Room> rooms, String cursor) {}

    public static void register() {
        ProviderManager.addIQProvider("result", NS, new IQProvider<SearchIq>() {
            @Override
            public SearchIq parse(XmlPullParser xml, int depth, XmlEnvironment env)
                    throws IOException, XmlPullParserException {
                return new SearchIq(StandardExtensionElementProvider.INSTANCE.parse(xml, depth, env));
            }
        });
    }

    static StandardExtensionElement request(String keyword, String after) {
        var form = StandardExtensionElement.builder("x", FORM).addAttribute("type", "submit")
                .addElement(field("FORM_TYPE", "hidden", "urn:xmpp:channel-search:0:search-params"))
                .addElement(field("q", "text-single", keyword))
                .addElement(field("types", "list-multi", "xep-0045"));
        var pagination = StandardExtensionElement.builder("set", RSM).addElement("max", "20");
        if (after != null) pagination.addElement("after", after);
        return StandardExtensionElement.builder("search", NS)
                .addElement(form.build()).addElement(pagination.build()).build();
    }

    private static StandardExtensionElement field(String name, String kind, String value) {
        return StandardExtensionElement.builder("field", FORM).addAttribute("var", name)
                .addAttribute("type", kind).addElement("value", value).build();
    }

    public static Page search(XMPPConnection connection, Jid service, String keyword, String after)
            throws Exception {
        var request = new SearchIq(request(keyword, after));
        request.setType(IQ.Type.get);
        request.setTo(service);
        IQ reply = connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
        if (!(reply instanceof SearchIq result) || !service.equals(reply.getFrom()))
            throw new IOException("Unexpected room directory response");
        return readPage(result.payload);
    }

    static Page readPage(StandardExtensionElement result) {
        var rooms = new ArrayList<Room>();
        for (var item : result.getElements("item", NS)) {
            String address = item.getAttributeValue("address");
            if (address == null || address.contains("/")) continue;
            try {
                var jid = JidCreate.entityBareFrom(address);
                String name = childText(item, "name", NS);
                String description = childText(item, "description", NS);
                rooms.add(new Room(jid, name == null || name.isBlank() ? address : name, description));
            } catch (XmppStringprepException invalid) {
                // A directory can contain entries that this client cannot join.
            }
        }
        var paging = result.getFirstElement("set", RSM);
        String cursor = paging == null ? null : childText(paging, "last", RSM);
        return new Page(rooms, rooms.isEmpty() || cursor == null || cursor.isBlank() ? null : cursor);
    }

    private static String childText(StandardExtensionElement parent, String name, String namespace) {
        var child = parent.getFirstElement(name, namespace);
        return child == null ? null : child.getText();
    }

    private static final class SearchIq extends IQ {
        private final StandardExtensionElement payload;

        SearchIq(StandardExtensionElement payload) {
            super(payload.getElementName(), NS);
            this.payload = payload;
        }

        @Override protected IQChildElementXmlStringBuilder getIQChildElementBuilder(IQChildElementXmlStringBuilder xml) {
            xml.rightAngleBracket();
            for (var child : payload.getElements()) xml.append(child.toXML(XmlEnvironment.EMPTY));
            return xml;
        }
    }
}
