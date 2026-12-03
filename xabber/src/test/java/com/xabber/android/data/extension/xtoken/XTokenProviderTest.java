package com.xabber.android.data.extension.xtoken;


import org.junit.Before;
import org.junit.Test;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.util.PacketParserUtils;


import static junit.framework.TestCase.assertNotNull;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class XTokenProviderTest {

    private XTokenProvider provider;
    private String stringToken;

    @Before
    public void setUp() throws Exception {
        org.jivesoftware.smack.xml.SmackXmlParser.setXmlPullParserFactory(
                new org.jivesoftware.smack.xml.stax.StaxXmlPullParserFactory());
        provider = new XTokenProvider();

        stringToken = "<x xmlns='https://nr084.github.io/xabber-ng/protocol/auth-tokens'>" +
                "<token>VkpTYqfpPcLpwciTRtgHaV7BC9O9kY</token>" +
                "<expire>1536322632</expire>" +
                "<token-uid>49975a48609793c5c93f5e9264f6706f04164</token-uid>" +
                "</x>";
    }

    @Test
    public void parse() {
        XTokenIQ element = parseString(stringToken);
        assertNotNull(element);
        assertEquals("VkpTYqfpPcLpwciTRtgHaV7BC9O9kY", element.getToken());
        assertEquals("49975a48609793c5c93f5e9264f6706f04164", element.getUid());
        assertEquals(1536322632000L, element.getExpire());
    }

    private XTokenIQ parseString(String source) {
        XTokenIQ result = null;
        try {
            XmlPullParser parser = PacketParserUtils.getParserFor(source);
            result = provider.parse(parser, parser.getDepth(), XmlEnvironment.EMPTY);
        } catch (Exception e) {
            fail("Exception while parsing: " + e.toString());
        }
        return result;
    }
}