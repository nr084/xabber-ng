/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.xmpp.parse;

import java.io.IOException;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;

/** Progress and termination guarantees for extension parsers exposed to the network. */
public final class XmlReader {
    private XmlReader() { }
    public static boolean nextChild(XmlPullParser parser,int parentDepth) throws IOException,XmlPullParserException {
        for(int events=0;events<8192;events++) {
            XmlPullParser.Event event=parser.next();
            if(event==XmlPullParser.Event.END_DOCUMENT) throw new IOException("Truncated XMPP extension");
            if(event==XmlPullParser.Event.END_ELEMENT && parser.getDepth()==parentDepth) return false;
            if(event==XmlPullParser.Event.START_ELEMENT && parser.getDepth()==parentDepth+1) return true;
            if(parser.getDepth()>parentDepth+64) throw new IOException("XMPP extension is too deeply nested");
        }
        throw new IOException("XMPP extension exceeds parser event limit");
    }
    public static void skip(XmlPullParser parser) throws IOException,XmlPullParserException {
        int depth=parser.getDepth();
        for(int events=0;events<8192;events++) {
            XmlPullParser.Event event=parser.next();
            if(event==XmlPullParser.Event.END_DOCUMENT) throw new IOException("Truncated XMPP extension");
            if(event==XmlPullParser.Event.END_ELEMENT && parser.getDepth()==depth) return;
            if(parser.getDepth()>depth+64) throw new IOException("XMPP extension is too deeply nested");
        }
        throw new IOException("XMPP extension exceeds parser event limit");
    }
    public static String text(XmlPullParser parser) throws IOException,XmlPullParserException {
        String value=parser.nextText();
        if(value.length()>65536) throw new IOException("XMPP extension field exceeds text limit");
        return value;
    }
    public static long nonNegative(String value) {
        try { long result=Long.parseLong(value);return result<0?0:result; }
        catch(NumberFormatException e) { return 0; }
    }
}
