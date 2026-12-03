package com.xabber.android.data.call;

import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class JingleFingerprintTest {
    @Test public void sha256OfferAndAnswerRoundTrip() {
        String line = "a=fingerprint:sha-256 " + String.join(":", Collections.nCopies(32, "AC"));
        for (String setup : new String[]{"a=setup:actpass", "a=setup:active", "a=setup:passive"}) {
            JingleFingerprint fingerprint = JingleFingerprint.fromSdp(line, setup);
            assertNotNull(fingerprint);
            assertEquals(line + "\r\n" + setup + "\r\n",
                    JingleFingerprint.fromElement(fingerprint.toElement()).toSdp());
        }
        assertNull(JingleFingerprint.fromSdp(line, "a=setup:holdconn"));
        assertNull(JingleFingerprint.fromSdp(line.substring(0, line.length() - 3), "a=setup:active"));
    }
}
