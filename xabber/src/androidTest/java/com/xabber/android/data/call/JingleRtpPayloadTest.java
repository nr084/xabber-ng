package com.xabber.android.data.call;

import org.junit.Test;
import static org.junit.Assert.*;

public class JingleRtpPayloadTest {
    @Test public void decodesStaticG711WithoutGuessingDynamicPayloads() {
        assertEquals("a=rtpmap:0 PCMU/8000\r\n", decodeId("0"));
        assertEquals("a=rtpmap:8 PCMA/8000\r\n", decodeId("8"));
        assertNull(decodeId("96"));
    }

    private static String decodeId(String id) {
        return JingleRtpPayload.toSdp(org.jivesoftware.smack.packet.StandardExtensionElement
                .builder("payload-type", JingleInvitation.RTP).addAttribute("id", id).build());
    }
    @Test public void opusAndVp8KeepNegotiatedPayloadIds() {
        String audio = "a=rtpmap:111 opus/48000/2";
        String params = "a=fmtp:111 minptime=10;useinbandfec=1";
        assertEquals(audio + "\r\n" + params + "\r\n", JingleRtpPayload.toSdp(JingleRtpPayload.fromSdp(audio, params)));
        String video = "a=rtpmap:96 VP8/90000";
        assertEquals(video + "\r\n", JingleRtpPayload.toSdp(JingleRtpPayload.fromSdp(video, null)));
        assertNull(JingleRtpPayload.fromSdp(video, params));
    }
}
