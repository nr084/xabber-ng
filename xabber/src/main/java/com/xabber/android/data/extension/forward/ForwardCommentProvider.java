package com.xabber.android.data.extension.forward;

import com.xabber.xmpp.parse.XmlReader;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.provider.ExtensionElementProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;

import java.io.IOException;

public class ForwardCommentProvider extends ExtensionElementProvider<ForwardComment> {

    @Override
    public ForwardComment parse(XmlPullParser parser, int initialDepth, XmlEnvironment environment)
            throws IOException, XmlPullParserException {
        StringBuilder comment = new StringBuilder();
        while (true) {
            switch (parser.next()) {
                case TEXT_CHARACTERS:
                    comment.append(parser.getText());
                    if (comment.length() > 65536) {
                        throw new IOException("Forward comment exceeds text limit");
                    }
                    break;
                case START_ELEMENT:
                    XmlReader.skip(parser);
                    break;
                case END_ELEMENT:
                    return new ForwardComment(comment.toString());
                case END_DOCUMENT:
                    throw new IOException("Truncated forward comment");
                default:
                    break;
            }
        }
    }
}
