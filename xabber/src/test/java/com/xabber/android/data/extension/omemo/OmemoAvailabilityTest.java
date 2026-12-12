package com.xabber.android.data.extension.omemo;

import java.util.List;
import org.junit.Test;
import org.jivesoftware.smackx.omemo.trust.TrustState;
import static com.xabber.android.data.extension.omemo.OmemoSessions.*;
import static org.junit.Assert.assertEquals;

public class OmemoAvailabilityTest {
    @Test public void distinguishesMissingFromUnreachable() {
        assertEquals(Availability.EMPTY, summarize(List.of(), 0, null));
        assertEquals(Availability.FAILED, summarize(List.of(), 1, null));
        assertEquals(Availability.FAILED, summarize(List.of(), 0, LegacyListStatus.TIMEOUT));
        assertEquals(Availability.DENIED, summarize(List.of(), 0, LegacyListStatus.ACCESS_DENIED));
    }

    @Test public void neverReportsPartialOrChangedKeysAsVerified() {
        var known = new Device(null, null, TrustState.trusted, false);
        assertEquals(Availability.VERIFIED, summarize(List.of(known), 0, null));
        assertEquals(Availability.PARTIAL, summarize(List.of(known), 1, null));
        assertEquals(Availability.REVIEW, summarize(List.of(known,
                new Device(null, null, TrustState.trusted, true)), 0, null));
        for (var trust : List.of(TrustState.untrusted, TrustState.undecided))
            assertEquals(Availability.REVIEW, summarize(List.of(known,
                    new Device(null, null, trust, false)), 0, null));
    }
}
