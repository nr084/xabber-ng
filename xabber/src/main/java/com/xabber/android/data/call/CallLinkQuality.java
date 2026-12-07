package com.xabber.android.data.call;

import java.util.HashMap;
import java.util.Map;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;
import com.xabber.android.data.call.OutgoingMediaSession.LinkQuality;

/** Evaluates media transport over consecutive samples instead of using Wi-Fi signal strength. */
final class CallLinkQuality {
    private record Packets(long received, long lost) {}

    private Map<String, Packets> previous = Map.of();
    private LinkQuality shown = LinkQuality.CHECKING;
    private LinkQuality candidate = LinkQuality.CHECKING;
    private int consecutive;

    LinkQuality sample(RTCStatsReport report) {
        Map<String, Packets> current = new HashMap<>();
        double rtt = -1;
        double jitter = -1;
        double loss = -1;
        Map<String, RTCStats> stats = report.getStatsMap();
        for (RTCStats item : stats.values()) {
            Map<String, Object> values = item.getMembers();
            if ("transport".equals(item.getType()) && values.get("selectedCandidatePairId") instanceof String pairId) {
                RTCStats pair = stats.get(pairId);
                if (pair != null) rtt = Math.max(rtt, number(pair.getMembers().get("currentRoundTripTime")));
            }
            if (!"inbound-rtp".equals(item.getType()) || Boolean.TRUE.equals(values.get("isRemote"))) continue;
            double received = number(values.get("packetsReceived"));
            double lost = number(values.get("packetsLost"));
            if (received >= 0 && lost >= 0) {
                Packets now = new Packets((long) received, (long) lost);
                current.put(item.getId(), now);
                Packets before = previous.get(item.getId());
                if (before != null && now.received >= before.received && now.lost >= before.lost) {
                    long good = now.received - before.received;
                    long bad = now.lost - before.lost;
                    if (good + bad >= 10) loss = Math.max(loss, (double) bad / (good + bad));
                    if (good > 0) jitter = Math.max(jitter, number(values.get("jitter")));
                }
            }
        }
        previous = current;
        LinkQuality measured = rtt >= 0.6 || loss >= 0.10 || jitter >= 0.08 ? LinkQuality.WEAK
                : rtt >= 0.3 || loss >= 0.03 || jitter >= 0.04 ? LinkQuality.UNSTABLE
                : rtt >= 0 || loss >= 0 || jitter >= 0 ? LinkQuality.GOOD : LinkQuality.CHECKING;
        if (measured != candidate) {
            candidate = measured;
            consecutive = 0;
        }
        if (consecutive < 2 && ++consecutive == 2) shown = candidate;
        return shown;
    }

    LinkQuality disconnected(boolean wasConnected) {
        previous = Map.of();
        consecutive = 0;
        shown = candidate = wasConnected ? LinkQuality.WEAK : LinkQuality.CHECKING;
        return shown;
    }

    private static double number(Object value) {
        if (!(value instanceof Number number)) return -1;
        double result = number.doubleValue();
        return Double.isFinite(result) ? result : -1;
    }
}
