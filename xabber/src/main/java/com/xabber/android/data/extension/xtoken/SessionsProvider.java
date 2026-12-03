/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.xtoken;

import com.xabber.xmpp.parse.XmlReader;
import org.jivesoftware.smack.provider.IQProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smack.packet.XmlEnvironment;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class SessionsProvider extends IQProvider<SessionsIQ> {
    @Override public SessionsIQ parse(XmlPullParser parser,int initialDepth,XmlEnvironment environment)
            throws IOException,XmlPullParserException {
        int depth=parser.getDepth();List<Session> sessions=new ArrayList<>();int children=0;
        while(XmlReader.nextChild(parser,depth)) {
            if(++children>1024)throw new IOException("Too many authentication sessions");
            if(Session.ELEMENT.equals(parser.getName())&&SessionsIQ.NAMESPACE.equals(parser.getNamespace())) {
                Session session=parseSession(parser);if(session!=null)sessions.add(session);
            } else XmlReader.skip(parser);
        }
        return new SessionsIQ(sessions);
    }
    private Session parseSession(XmlPullParser parser) throws IOException,XmlPullParserException {
        int depth=parser.getDepth();String client=null,device=null,uid=null,ip=null;long expire=0,lastAuth=0;
        while(XmlReader.nextChild(parser,depth)) {
            if(!SessionsIQ.NAMESPACE.equals(parser.getNamespace())) {XmlReader.skip(parser);continue;}
            switch(parser.getName()) {
                case Session.ELEMENT_CLIENT:client=XmlReader.text(parser);break;
                case Session.ELEMENT_DEVICE:device=XmlReader.text(parser);break;
                case Session.ELEMENT_TOKEN_UID:uid=XmlReader.text(parser);break;
                case Session.ELEMENT_IP:ip=XmlReader.text(parser);break;
                case Session.ELEMENT_EXPIRE:expire=XmlReader.nonNegative(XmlReader.text(parser));break;
                case Session.ELEMENT_LAST_AUTH:lastAuth=XmlReader.nonNegative(XmlReader.text(parser));break;
                default:XmlReader.skip(parser);
            }
        }
        return client==null||device==null||uid==null||ip==null?null:new Session(client,device,uid,ip,TimeUnit.SECONDS.toMillis(expire),TimeUnit.SECONDS.toMillis(lastAuth));
    }
}
