package com.xabber.android.data.xaccount;

import java.io.IOException;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.provider.IQProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;

/** Parser for XEP-0070 HTTP authentication requests. */
public class HttpConfirmIqProvider extends IQProvider<HttpConfirmIq> {
    @Override public HttpConfirmIq parse(XmlPullParser parser, int initialDepth,
            XmlEnvironment xmlEnvironment) throws IOException, XmlPullParserException {
        HttpConfirmIq confirm = new HttpConfirmIq();
        confirm.setUrl(parser.getAttributeValue("", HttpConfirmIq.PROP_URL));
        confirm.setId(parser.getAttributeValue("", HttpConfirmIq.PROP_ID));
        confirm.setMethod(parser.getAttributeValue("", HttpConfirmIq.PROP_METHOD));
        // Consume the complete element, including any unknown nested extensions.
        while (!(parser.getEventType() == XmlPullParser.Event.END_ELEMENT && parser.getDepth() == initialDepth)) {
            if (parser.next() == XmlPullParser.Event.END_DOCUMENT) {
                throw new IOException("Truncated HTTP authentication request");
            }
        }
        return confirm;
    }
}
