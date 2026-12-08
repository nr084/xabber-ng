/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.references;

import com.xabber.xmpp.parse.XmlReader;
import org.jivesoftware.smack.provider.ExtensionElementProvider;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.forward.packet.Forwarded;
import org.jivesoftware.smackx.forward.provider.ForwardedProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smack.parsing.SmackParsingException;
import org.jivesoftware.smack.packet.XmlEnvironment;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Compatibility parser for old Xabber reference payloads; unknown children are skipped. */
public final class ReferencesProvider extends ExtensionElementProvider<ExtensionElement> {
    @Override public ExtensionElement parse(XmlPullParser parser,int initialDepth,XmlEnvironment environment)
            throws IOException,XmlPullParserException,SmackParsingException {
        int depth=parser.getDepth();
        if(!ReferenceElement.NAMESPACE.equals(parser.getNamespace())) { return skipUnsupportedReference(parser); }
        ReferenceElement.Type type;
        int begin,end;
        try {
            type=ReferenceElement.Type.valueOf(parser.getAttributeValue("",ReferenceElement.ATTRIBUTE_TYPE));
            String start=parser.getAttributeValue("",ReferenceElement.ATTRIBUTE_BEGIN);
            String finish=parser.getAttributeValue("",ReferenceElement.ATTRIBUTE_END);
            begin=start==null?0:Integer.parseInt(start);end=finish==null?0:Integer.parseInt(finish);
            if(begin<0||end<begin)throw new IllegalArgumentException();
        } catch(IllegalArgumentException|NullPointerException e) { return skipUnsupportedReference(parser); }
        List<Forwarded> forwarded=new ArrayList<>();List<RefMedia> media=new ArrayList<>();
        boolean bold=false,italic=false,underline=false,strike=false;String uri=null,marker="> ";RefUser user=null;
        int children=0;
        while(XmlReader.nextChild(parser,depth)) {
            if(++children>128)throw new IOException("Too many reference children");
            String name=parser.getName();String namespace=parser.getNamespace();
            if(Forwarded.ELEMENT.equals(name)&&Forwarded.NAMESPACE.equals(namespace)) {
                forwarded.add(ForwardedProvider.INSTANCE.parse(parser));
            } else if(RefUser.ELEMENT.equals(name)&&RefUser.NAMESPACE.equals(namespace)) {
                user=parseUser(parser);
            } else if(!ReferenceElement.NAMESPACE.equals(namespace)) {
                XmlReader.skip(parser);
            } else if(RefMedia.ELEMENT.equals(name)) {
                RefMedia item=parseMedia(parser);if(item!=null)media.add(item);
            } else if(ReferenceElement.ELEMENT_BOLD.equals(name)) {bold=true;XmlReader.skip(parser);
            } else if(ReferenceElement.ELEMENT_ITALIC.equals(name)) {italic=true;XmlReader.skip(parser);
            } else if(ReferenceElement.ELEMENT_UNDERLINE.equals(name)) {underline=true;XmlReader.skip(parser);
            } else if(ReferenceElement.ELEMENT_STRIKE.equals(name)) {strike=true;XmlReader.skip(parser);
            } else if(ReferenceElement.ELEMENT_URI.equals(name)) {uri=XmlReader.text(parser);
            } else if(ReferenceElement.ELEMENT_MARKER.equals(name)) {marker=XmlReader.text(parser);
            } else XmlReader.skip(parser);
        }
        switch(type) {
            case forward:return new Forward(begin,end,forwarded);
            case media:return new Media(begin,end,media);
            case markup:return new Markup(begin,end,bold,italic,underline,strike,uri);
            case quote:return new Quote(begin,end,marker);
            case mention:return new Mention(begin,end,uri);
            case groupchat:return user==null?unsupportedReference():new Groupchat(begin,end,user);
            default:return unsupportedReference();
        }
    }
    private static ExtensionElement skipUnsupportedReference(XmlPullParser parser)
            throws IOException, XmlPullParserException {
        XmlReader.skip(parser);
        return unsupportedReference();
    }

    private static ExtensionElement unsupportedReference() {
        // Smack requires a non-null extension. Consumers only interpret typed references.
        return StandardExtensionElement.builder(ReferenceElement.ELEMENT, ReferenceElement.NAMESPACE).build();
    }

    private RefMedia parseMedia(XmlPullParser parser) throws IOException,XmlPullParserException {
        int depth=parser.getDepth();RefFile file=null;String uri=null;
        while(XmlReader.nextChild(parser,depth)) {
            if(!ReferenceElement.NAMESPACE.equals(parser.getNamespace())) {XmlReader.skip(parser);continue;}
            if(RefFile.ELEMENT.equals(parser.getName()))file=parseFile(parser);
            else if(RefMedia.ELEMENT_URI.equals(parser.getName()))uri=XmlReader.text(parser);
            else XmlReader.skip(parser);
        }
        return file==null||uri==null?null:new RefMedia(file,uri);
    }
    private RefFile parseFile(XmlPullParser parser) throws IOException,XmlPullParserException {
        int depth=parser.getDepth();RefFile.Builder builder=RefFile.newBuilder();
        while(XmlReader.nextChild(parser,depth)) {
            if(!ReferenceElement.NAMESPACE.equals(parser.getNamespace())) {XmlReader.skip(parser);continue;}
            switch(parser.getName()) {
                case RefFile.ELEMENT_MEDIA_TYPE:builder.setMediaType(XmlReader.text(parser));break;
                case RefFile.ELEMENT_NAME:builder.setName(XmlReader.text(parser));break;
                case RefFile.ELEMENT_DESC:builder.setDesc(XmlReader.text(parser));break;
                case RefFile.ELEMENT_HEIGHT:builder.setHeight((int)Math.min(Integer.MAX_VALUE,XmlReader.nonNegative(XmlReader.text(parser))));break;
                case RefFile.ELEMENT_WIDTH:builder.setWidth((int)Math.min(Integer.MAX_VALUE,XmlReader.nonNegative(XmlReader.text(parser))));break;
                case RefFile.ELEMENT_SIZE:builder.setSize(XmlReader.nonNegative(XmlReader.text(parser)));break;
                case RefFile.ELEMENT_DURATION:builder.setDuration(XmlReader.nonNegative(XmlReader.text(parser)));break;
                default:XmlReader.skip(parser);
            }
        }
        return builder.build();
    }
    private RefUser parseUser(XmlPullParser parser) throws IOException,XmlPullParserException {
        int depth=parser.getDepth();String id=parser.getAttributeValue("",RefUser.ATTR_ID);
        String nickname=null,role=null,jid=null,badge=null,avatar=null;
        while(XmlReader.nextChild(parser,depth)) {
            if(RefUser.ELEMENT_METADATA.equals(parser.getName())&&RefUser.NAMESPACE_METADATA.equals(parser.getNamespace())) {
                int metadataDepth=parser.getDepth();
                while(XmlReader.nextChild(parser,metadataDepth)) {
                    if(RefUser.ELEMENT_INFO.equals(parser.getName())&&RefUser.NAMESPACE_METADATA.equals(parser.getNamespace()))avatar=parser.getAttributeValue("",RefUser.ATTR_URL);
                    XmlReader.skip(parser);
                }
            } else if(!RefUser.NAMESPACE.equals(parser.getNamespace()))XmlReader.skip(parser);
            else switch(parser.getName()) {
                case RefUser.ELEMENT_JID:jid=XmlReader.text(parser);break;
                case RefUser.ELEMENT_BADGE:badge=XmlReader.text(parser);break;
                case RefUser.ELEMENT_NICKNAME:nickname=XmlReader.text(parser);break;
                case RefUser.ELEMENT_ROLE:role=XmlReader.text(parser);break;
                default:XmlReader.skip(parser);
            }
        }
        if(id==null||nickname==null||role==null)return null;
        RefUser user=new RefUser(id,nickname,role);user.setBadge(badge);user.setJid(jid);user.setAvatar(avatar);return user;
    }
}
