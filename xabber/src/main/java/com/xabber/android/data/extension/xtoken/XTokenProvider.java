/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.xtoken;

import com.xabber.xmpp.parse.XmlReader;
import org.jivesoftware.smack.provider.IQProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smack.packet.XmlEnvironment;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

public final class XTokenProvider extends IQProvider<XTokenIQ> {
    @Override public XTokenIQ parse(XmlPullParser parser,int initialDepth,XmlEnvironment environment)
            throws IOException,XmlPullParserException {
        int depth=parser.getDepth();String token=null,uid=null;long expiry=0;int children=0;
        while(XmlReader.nextChild(parser,depth)) {
            if(++children>128)throw new IOException("Too many authentication fields");
            if(!XTokenIQ.NAMESPACE.equals(parser.getNamespace())) {XmlReader.skip(parser);continue;}
            switch(parser.getName()) {
                case XTokenIQ.ELEMENT_TOKEN:token=XmlReader.text(parser);break;
                case XTokenIQ.ELEMENT_TOKEN_UID:uid=XmlReader.text(parser);break;
                case XTokenIQ.ELEMENT_EXPIRE:expiry=XmlReader.nonNegative(XmlReader.text(parser));break;
                default:XmlReader.skip(parser);
            }
        }
        if(token==null||uid==null)throw new IOException("Incomplete authentication token response");
        return new XTokenIQ(token,uid,TimeUnit.SECONDS.toMillis(expiry));
    }
}
