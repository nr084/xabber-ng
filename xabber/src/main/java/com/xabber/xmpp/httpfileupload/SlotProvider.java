package com.xabber.xmpp.httpfileupload;

import com.xabber.xmpp.ProviderUtils;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.provider.IQProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smack.parsing.SmackParsingException;
import org.jivesoftware.smack.packet.XmlEnvironment;
import java.io.IOException;


/**
 * http://xmpp.org/extensions/xep-0363.html
 */
public class SlotProvider  extends IQProvider<Slot> {
    public SlotProvider() {
    }

    @Override
    public Slot parse(XmlPullParser parser, int initialDepth, XmlEnvironment xmlEnvironment) throws XmlPullParserException, IOException, SmackParsingException {
        Slot slot = new Slot();

        boolean done = false;
        while (!done) {
            XmlPullParser.Event eventType = parser.next();
            if (eventType == XmlPullParser.Event.START_ELEMENT) {
                if (parser.getName().equals(Slot.GET)) {
                    slot.setGetUrl(ProviderUtils.parseText(parser));
                }
                if (parser.getName().equals(Slot.PUT)) {
                    slot.setPutUrl(ProviderUtils.parseText(parser));
                }
            } else if (eventType == XmlPullParser.Event.END_ELEMENT && parser.getName().equals(Slot.ELEMENT_NAME)) {
                done = true;
            }
        }

        return slot;
    }
}
