package com.xabber.android.data.message;

import java.io.IOException;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.provider.ExtensionElementProvider;
import org.jivesoftware.smack.util.XmlStringBuilder;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smackx.fallback_indication.element.FallbackIndicationElement;

/** Retains XEP-0428 ranges while supporting Smack 4.4's marker API. */
public final class MessageFallback extends FallbackIndicationElement {
    public final StandardExtensionElement element;

    private MessageFallback(StandardExtensionElement element) {
        this.element = element;
    }

    @Override public XmlStringBuilder toXML(XmlEnvironment environment) {
        return element.toXML(environment);
    }

    public static final class Provider extends ExtensionElementProvider<MessageFallback> {
        @Override public MessageFallback parse(XmlPullParser parser, int depth, XmlEnvironment environment)
                throws IOException, XmlPullParserException {
            return new MessageFallback(StandardExtensionElementProvider.INSTANCE.parse(parser, depth, environment));
        }
    }
}
