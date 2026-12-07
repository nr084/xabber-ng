package com.xabber.android.data.call;

import static com.xabber.android.data.call.OutgoingMediaSession.LinkQuality.*;
import static org.junit.Assert.assertEquals;

import java.util.Map;
import org.junit.Test;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;

public class CallLinkQualityTest {
    @Test public void qualityRequiresTwoConsistentSamplesAndRecovers() {
        CallLinkQuality quality = new CallLinkQuality();
        assertEquals(CHECKING, quality.sample(report(0.06, 100, 0)));
        assertEquals(GOOD, quality.sample(report(0.06, 200, 0)));
        assertEquals(GOOD, quality.sample(report(0.35, 300, 0)));
        assertEquals(UNSTABLE, quality.sample(report(0.35, 400, 0)));
        assertEquals(UNSTABLE, quality.sample(report(0.06, 500, 20)));
        assertEquals(WEAK, quality.sample(report(0.06, 600, 40)));
        assertEquals(WEAK, quality.sample(report(0.06, 700, 40)));
        assertEquals(GOOD, quality.sample(report(0.06, 800, 40)));
    }

    @Test public void missingMetricsAndResetCountersDoNotLookLikePacketLoss() {
        CallLinkQuality quality = new CallLinkQuality();
        assertEquals(CHECKING, quality.sample(new RTCStatsReport(0, Map.of())));
        assertEquals(CHECKING, quality.sample(new RTCStatsReport(0, Map.of())));
        quality.sample(report(0.1, 1500, 100));
        assertEquals(GOOD, quality.sample(report(0.1, 10, 0)));
        assertEquals(WEAK, quality.disconnected(true));
        assertEquals(CHECKING, quality.disconnected(false));
    }

    private static RTCStatsReport report(double rtt, long received, long lost) {
        return new RTCStatsReport(0, Map.of(
                "transport", new RTCStats(0, "transport", "transport", Map.of("selectedCandidatePairId", "pair")),
                "pair", new RTCStats(0, "candidate-pair", "pair", Map.of("currentRoundTripTime", rtt)),
                "audio", new RTCStats(0, "inbound-rtp", "audio",
                        Map.of("packetsReceived", received, "packetsLost", lost, "jitter", 0.01))));
    }
}
