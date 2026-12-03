package com.xabber.android.data.extension.references;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.*;

public class RefFileTest {
    String xml;
    RefFile.Builder builder;

    @Before
    public void setUp() throws Exception {
        builder = RefFile.newBuilder();
        builder.setMediaType("image/jpeg");
        builder.setName("summit.jpg");
        builder.setHeight(150);
        builder.setWidth(160);
        builder.setSize(3032449);
        builder.setDesc("Photo from the summit.");

        xml = "<file><media-type>image/jpeg</media-type><name>summit.jpg</name><height>150</height><width>160</width>" +
                "<size>3032449</size><desc>Photo from the summit.</desc></file>";
    }

    @Test
    public void toXML() {
        assertEquals(xml, builder.build().toXML(org.jivesoftware.smack.packet.XmlEnvironment.EMPTY).toString());
    }
    @Test public void escapesUntrustedFilenameAndDescription() {
        String result=RefFile.newBuilder().setName("<evil>&name").setDesc("</file><evil/>").build()
                .toXML(org.jivesoftware.smack.packet.XmlEnvironment.EMPTY).toString();
        assertTrue(result.contains("&lt;evil&gt;&amp;name"));
        assertFalse(result.contains("<evil"));
    }
}