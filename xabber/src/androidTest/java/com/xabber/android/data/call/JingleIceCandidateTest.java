package com.xabber.android.data.call;

import org.junit.Test;
import static org.junit.Assert.*;

public class JingleIceCandidateTest {
    @Test public void ipv6RelayRoundTrip() {
        String sdp = "candidate:5 1 udp 16777215 2001:db8::2 45664 typ relay raddr 192.0.2.1 rport 8998 generation 0 network-id 2";
        assertEquals(sdp, JingleIceCandidate.toSdp(JingleIceCandidate.fromSdp(sdp)));
    }

    @Test public void unsupportedTransportOrInvalidAddressIsSkipped() {
        assertNull(JingleIceCandidate.fromSdp("candidate:5 1 tcp 123 192.0.2.1 8000 typ host"));
        assertNull(JingleIceCandidate.fromSdp("candidate:5 1 udp 123 999.0.2.1 8000 typ host"));
    }
}
