package com.xabber.android.data.call;

import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.webrtc.PeerConnectionFactory;
import org.webrtc.RtpCapabilities;
import org.webrtc.MediaStreamTrack;
import static org.junit.Assert.assertTrue;

public class WebRtcEngineTest {
    @Test public void nativeEngineProvidesAudioAndVideoCodecs() {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions
                .builder(InstrumentationRegistry.getInstrumentation().getTargetContext())
                .createInitializationOptions());
        PeerConnectionFactory engine = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new org.webrtc.SoftwareVideoEncoderFactory())
                .createPeerConnectionFactory();
        try {
            RtpCapabilities audio = engine.getRtpSenderCapabilities(MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO);
            RtpCapabilities video = engine.getRtpSenderCapabilities(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO);
            assertTrue(audio.codecs.stream().anyMatch(codec -> "opus".equalsIgnoreCase(codec.name)));
            assertTrue(video.codecs.stream().anyMatch(codec -> "VP8".equalsIgnoreCase(codec.name)));
        } finally {
            engine.dispose();
        }
    }
}
