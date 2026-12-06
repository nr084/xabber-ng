/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.call;

import org.jivesoftware.smack.packet.IqData;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.SmackParsingException;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.util.ParserUtils;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleAction;
import org.jivesoftware.smackx.jingle.provider.JingleProvider;

import java.io.IOException;
import java.util.ArrayList;

/** Keeps Jingle extension subtrees separate from the session's media contents. */
public final class JingleEnvelopeProvider extends JingleProvider {
    @Override public Jingle parse(XmlPullParser parser, int depth, IqData data, XmlEnvironment environment)
            throws XmlPullParserException, IOException, SmackParsingException {
        var builder = Jingle.builder(data)
                .setSessionId(parser.getAttributeValue("", Jingle.SESSION_ID_ATTRIBUTE_NAME))
                .setAction(JingleAction.fromString(parser.getAttributeValue("", Jingle.ACTION_ATTRIBUTE_NAME)))
                .setInitiator(ParserUtils.getFullJidAttribute(parser, Jingle.INITIATOR_ATTRIBUTE_NAME))
                .setResponder(ParserUtils.getFullJidAttribute(parser, Jingle.RESPONDER_ATTRIBUTE_NAME));

        var groups = new ArrayList<StandardExtensionElement>();
        while (true) {
            var event = parser.next();
            if (event == XmlPullParser.Event.END_ELEMENT && parser.getDepth() == depth) break;
            if (event != XmlPullParser.Event.START_ELEMENT || parser.getDepth() != depth + 1) continue;

            String element = parser.getName();
            String namespace = parser.getNamespace();
            if (Jingle.NAMESPACE.equals(namespace) && "content".equals(element)) {
                builder.addJingleContent(parseJingleContent(parser, depth + 1));
            } else if (Jingle.NAMESPACE.equals(namespace) && "reason".equals(element)) {
                builder.setReason(parseJingleReason(parser));
            } else {
                var extension = StandardExtensionElementProvider.INSTANCE.parse(parser, depth + 1, environment);
                if (JingleGrouping.NAMESPACE.equals(namespace) && "group".equals(element)) groups.add(extension);
            }
        }
        Jingle stanza = builder.build();
        for (var group : groups) stanza.addExtension(group);
        return stanza;
    }
}
