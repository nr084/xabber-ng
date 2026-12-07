package com.xabber.android.data.extension.httpfileupload;

import org.jivesoftware.smack.util.PacketParserUtils;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class UploadSizeErrorTest {
    @Test
    public void readsLimitsFromCurrentAndLegacyUploadErrors() throws Exception {
        for (String namespace : new String[]{"urn:xmpp:http:upload:0", "urn:xmpp:http:upload"}) {
            assertEquals(Long.valueOf(20000), parseLimit(
                    "<file-too-large xmlns='" + namespace + "'><max-file-size>20000</max-file-size></file-too-large>"));
        }
    }

    @Test
    public void missingOrInvalidLimitStillReportsOversize() throws Exception {
        assertEquals(Long.valueOf(0), parseLimit("<file-too-large xmlns='urn:xmpp:http:upload:0'/>"));
        assertEquals(Long.valueOf(0), parseLimit(
                "<file-too-large xmlns='urn:xmpp:http:upload:0'><max-file-size>unknown</max-file-size></file-too-large>"));
        assertNull(parseLimit(""));
    }

    private Long parseLimit(String extension) throws Exception {
        UploadSizeError.registerProvider();
        var stanza = PacketParserUtils.parseStanza("<iq type='error' id='slot'>"
                + "<error type='modify'><not-acceptable xmlns='urn:ietf:params:xml:ns:xmpp-stanzas'/>"
                + extension + "</error></iq>");
        return UploadSizeError.getLimit(stanza.getError());
    }
}
