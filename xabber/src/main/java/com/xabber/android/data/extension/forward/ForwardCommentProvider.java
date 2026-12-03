package com.xabber.android.data.extension.forward;

import android.util.Log;

import org.jivesoftware.smack.provider.ExtensionElementProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smack.parsing.SmackParsingException;
import org.jivesoftware.smack.packet.XmlEnvironment;
import java.io.IOException;

public class ForwardCommentProvider extends ExtensionElementProvider<ForwardComment> {

    @Override
    public ForwardComment parse(XmlPullParser parser, int initialDepth, XmlEnvironment xmlEnvironment) throws IOException, XmlPullParserException, SmackParsingException {
        String comment = null;

        outerloop: while (true) {
            XmlPullParser.Event eventType = parser.getEventType();
            switch (eventType) {
                case START_ELEMENT:
                    if (parser.getEventType() == XmlPullParser.Event.START_ELEMENT
                        && ForwardComment.ELEMENT.equals(parser.getName())
                        && ForwardComment.NAMESPACE.equals(parser.getNamespace())) {
                        try {
                            comment = parser.nextText();
                        } catch (Exception e) { Log.d("CommentProvider", "error in parsing"); }
                    } else parser.next();
                    break;
                case END_ELEMENT:
                    if (parser.getDepth() == initialDepth) {
                        break outerloop;
                    }
                    break;
                default:
                    parser.next();
            }
        }
        if (comment != null) return new ForwardComment(comment);
        else return null;
    }
}
