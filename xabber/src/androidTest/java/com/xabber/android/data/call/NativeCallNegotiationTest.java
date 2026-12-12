package com.xabber.android.data.call;

import android.Manifest;
import android.os.Build;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.utils.LocalNetworkAccess;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.jivesoftware.smack.provider.ProviderManager;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import org.webrtc.*;
import static org.junit.Assert.*;

public class NativeCallNegotiationTest {

    @Test public void nativeResponderAcceptsJingleOfferAndCreatesAnswer() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        if (Build.VERSION.SDK_INT >= 28) {
            instrumentation.getUiAutomation().grantRuntimePermission(context.getPackageName(), Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 37) {
            instrumentation.getUiAutomation().grantRuntimePermission(context.getPackageName(), LocalNetworkAccess.PERMISSION);
        }
        // Account initialization is skipped in this test. Use the same parser as live calls.
        var previousProvider = ProviderManager.getIQProvider(Jingle.ELEMENT, Jingle.NAMESPACE);
        ProviderManager.addIQProvider(Jingle.ELEMENT, Jingle.NAMESPACE, new JingleEnvelopeProvider());
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(
                context).createInitializationOptions());
        PeerConnectionFactory factory = PeerConnectionFactory.builder()
                .setVideoDecoderFactory(new SoftwareVideoDecoderFactory())
                .setVideoEncoderFactory(new SoftwareVideoEncoderFactory()).createPeerConnectionFactory();
        PeerConnection.Observer observer = (PeerConnection.Observer) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{PeerConnection.Observer.class}, (p, method, args) -> null);
        PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(Collections.emptyList());
        PeerConnection caller = factory.createPeerConnection(config, observer);
        PeerConnection callee = factory.createPeerConnection(config, observer);
        VideoSource outgoing = factory.createVideoSource(false);
        VideoSource returning = factory.createVideoSource(false);
        VideoTrack outgoingTrack = factory.createVideoTrack("caller-video", outgoing);
        VideoTrack returningTrack = factory.createVideoTrack("callee-video", returning);
        AudioSource audio = factory.createAudioSource(new MediaConstraints());
        AudioTrack callerMic = factory.createAudioTrack("caller-mic", audio);
        AudioTrack calleeMic = factory.createAudioTrack("callee-mic", audio);
        try {
            assertNotNull(caller);
            assertNotNull(callee);
            caller.addTrack(callerMic);
            callee.addTrack(calleeMic);
            caller.addTrack(outgoingTrack);
            callee.addTrack(returningTrack);
            FullJid john = JidCreate.entityFullFrom("john@example.org/android");
            FullJid jane = JidCreate.entityFullFrom("jane@example.org/phone");
            Jingle initialOffer = JingleAnswer.createOffer(caller, john, jane, "native-call").get(10, TimeUnit.SECONDS);
            assertEquals(org.jivesoftware.smackx.jingle.element.JingleAction.session_initiate, initialOffer.getAction());
            assertEquals(jane, initialOffer.getTo());
            Jingle iq = JingleSessionOffer.initiate(john, jane, initialOffer.getSid(), gatheredDescription(caller));
            Jingle received = PacketParserUtils.parseStanza(iq.toXML().toString());
            received.setFrom(john);
            Jingle initialAnswer = JingleAnswer.create(callee, jane, john, received.getSid(), received)
                    .get(10, TimeUnit.SECONDS);
            assertEquals(org.jivesoftware.smackx.jingle.element.JingleAction.session_accept, initialAnswer.getAction());
            // This loopback test embeds gathered candidates instead of sending separate transport-info IQs.
            Jingle accepted = JingleSessionOffer.accept(jane, john, received.getSid(), gatheredDescription(callee));
            assertEquals(2, accepted.getContents().size());
            Jingle receivedAnswer = PacketParserUtils.parseStanza(accepted.toXML().toString());
            receivedAnswer.setFrom(jane);
            JingleAnswer.apply(caller, john, jane, received.getSid(), receivedAnswer).get(10, TimeUnit.SECONDS);
            assertEquals(PeerConnection.SignalingState.STABLE, caller.signalingState());
            assertEquals(PeerConnection.SignalingState.STABLE, callee.signalingState());
            for (int i = 0; i < 150 && (caller.connectionState() != PeerConnection.PeerConnectionState.CONNECTED
                    || callee.connectionState() != PeerConnection.PeerConnectionState.CONNECTED); i++) Thread.sleep(100);
            assertEquals(PeerConnection.PeerConnectionState.CONNECTED, caller.connectionState());
            assertEquals(PeerConnection.PeerConnectionState.CONNECTED, callee.connectionState());
            CompletableFuture<Integer> atCaller = receiveVideo(caller);
            CompletableFuture<Integer> atCallee = receiveVideo(callee);
            for (int i = 0; i < 100 && !(atCaller.isDone() && atCallee.isDone()); i++) {
                sendFrame(outgoing, 160);
                sendFrame(returning, 240);
                Thread.sleep(100);
            }
            assertEquals(240, atCaller.get(1, TimeUnit.SECONDS).intValue());
            assertEquals(160, atCallee.get(1, TimeUnit.SECONDS).intValue());
            for (PeerConnection endpoint : new PeerConnection[]{caller, callee}) {
                long packets = 0;
                for (int i = 0; i < 50 && packets < 2; i++) {
                    Thread.sleep(100);
                    CompletableFuture<Long> receivedPackets = new CompletableFuture<>();
                    endpoint.getStats(report -> receivedPackets.complete(report.getStatsMap().values().stream()
                            .filter(stat -> "inbound-rtp".equals(stat.getType()) && "audio".equals(stat.getMembers().get("kind")))
                            .map(stat -> stat.getMembers().get("packetsReceived")).filter(Number.class::isInstance)
                            .mapToLong(n -> ((Number)n).longValue()).sum()));
                    packets = receivedPackets.get(2, TimeUnit.SECONDS);
                }
                assertTrue("Expected incoming audio packets at each endpoint", packets >= 2);
            }
        } finally {
            if (previousProvider == null) ProviderManager.removeIQProvider(Jingle.ELEMENT, Jingle.NAMESPACE);
            else ProviderManager.addIQProvider(Jingle.ELEMENT, Jingle.NAMESPACE, previousProvider);
            if (caller != null) caller.dispose();
            if (callee != null) callee.dispose();
            outgoingTrack.dispose();
            returningTrack.dispose();
            callerMic.dispose();
            calleeMic.dispose();
            audio.dispose();
            outgoing.dispose();
            returning.dispose();
            factory.dispose();
        }
    }

    @Test public void rejectsOffersOutsideAcceptedSessionBeforeAccessingMedia() throws Exception {
        FullJid self = JidCreate.entityFullFrom("receiver@example.org/android");
        FullJid caller = JidCreate.entityFullFrom("caller@example.org/phone");
        FullJid other = JidCreate.entityFullFrom("caller@example.org/tablet");
        Jingle offer = PacketParserUtils.parseStanza("<iq type='set' id='offer' from='" + caller
                + "' to='" + self + "'><jingle xmlns='urn:xmpp:jingle:1' action='session-initiate' sid='active'/></iq>");
        assertRejected(self, other, "active", offer);
        assertRejected(other, caller, "active", offer);
        assertRejected(self, caller, "expired", offer);
    }

    private static void assertRejected(FullJid self, FullJid caller, String sid, Jingle offer) throws Exception {
        try {
            JingleAnswer.create(null, self, caller, sid, offer).get(1, TimeUnit.SECONDS);
            fail("Unexpected offer accepted");
        } catch (java.util.concurrent.ExecutionException error) {
            assertTrue(error.getCause() instanceof IllegalArgumentException);
            assertEquals("Offer does not match the accepted call", error.getCause().getMessage());
        }
    }

    private static CompletableFuture<Integer> receiveVideo(PeerConnection peer) {
        CompletableFuture<Integer> received = new CompletableFuture<>();
        for (RtpReceiver receiver : peer.getReceivers()) {
            if (receiver.track() instanceof VideoTrack)
                ((VideoTrack)receiver.track()).addSink(frame -> received.complete(frame.getRotatedWidth()));
        }
        return received;
    }

    private static void sendFrame(VideoSource source, int width) {
        JavaI420Buffer buffer = JavaI420Buffer.allocate(width, 120);
        VideoFrame frame = new VideoFrame(buffer, 0, System.nanoTime());
        try { source.getCapturerObserver().onFrameCaptured(frame); }
        finally { frame.release(); }
    }

    private static String gatheredDescription(PeerConnection peer) throws InterruptedException {
        for (int i = 0; i < 100 && peer.iceGatheringState() != PeerConnection.IceGatheringState.COMPLETE; i++)
            Thread.sleep(100);
        assertEquals(PeerConnection.IceGatheringState.COMPLETE, peer.iceGatheringState());
        String sdp = peer.getLocalDescription().description;
        assertTrue("No native ICE candidate", sdp.contains("a=candidate:"));
        return sdp;
    }
}
