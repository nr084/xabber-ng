package com.xabber.android.data.call;

import android.content.Context;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.jingle.JingleManager;
import org.jivesoftware.smackx.jingle.JingleSessionHandler;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleContent;
import org.jivesoftware.smackx.jingle.element.UnknownJingleContentTransport;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.jingle.element.JingleAction;
import org.jivesoftware.smackx.jingle.element.JingleReason;
import org.jxmpp.jid.FullJid;
import org.webrtc.*;

/** Native media resources for one accepted outgoing invitation. */
public final class OutgoingMediaSession implements AutoCloseable {
    public enum VideoQuality {
        AUTO(640, 480, 24, null),
        DATA_SAVER(320, 240, 15, 250_000),
        HIGH(1280, 720, 30, 2_000_000);

        final int width, height, fps;
        final Integer maxBitrate;

        VideoQuality(int width, int height, int fps, Integer maxBitrate) {
            this.width = width;
            this.height = height;
            this.fps = fps;
            this.maxBitrate = maxBitrate;
        }
    }

    public enum LinkQuality { CHECKING, GOOD, UNSTABLE, WEAK }

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean closed;
    private PeerConnectionFactory factory;
    private PeerConnection peer;
    private AudioSource source;
    private AudioTrack microphone;
    private boolean microphoneMuted;
    private CameraVideoCapturer camera;
    private SurfaceTextureHelper captureThread;
    private VideoSource videoSource;
    private VideoTrack videoTrack;
    private RtpSender videoSender;
    private VideoQuality videoQuality = VideoQuality.AUTO;
    private final CallLinkQuality linkQuality = new CallLinkQuality();
    private boolean mediaConnected;
    private EglBase egl;
    private VideoSink remoteSink;
    private VideoTrack remoteVideo;

    public void setMicrophoneMuted(boolean muted) {
        submit(() -> {
            microphoneMuted = muted;
            if (microphone != null) microphone.setEnabled(!muted);
        });
    }

    public void setRemoteVideoSink(VideoSink sink) {
        submit(() -> {
            if (remoteVideo != null && remoteSink != null) remoteVideo.removeSink(remoteSink);
            remoteSink = sink;
            if (remoteVideo != null && sink != null) remoteVideo.addSink(sink);
        });
    }

    public static boolean canSwitchCamera(Context context) {
        return cameraEnumerator(context).getDeviceNames().length > 1;
    }

    private static CameraEnumerator cameraEnumerator(Context context) {
        return Camera2Enumerator.isSupported(context)
                ? new Camera2Enumerator(context) : new Camera1Enumerator(false);
    }

    private void startCamera(Context context) {
        CameraEnumerator cameras = cameraEnumerator(context);
        for (boolean preferFront : new boolean[]{true, false}) {
            for (String name : cameras.getDeviceNames()) {
                if (cameras.isFrontFacing(name) != preferFront) continue;
                camera = cameras.createCapturer(name, null);
                if (camera != null) break;
            }
            if (camera != null) break;
        }
        if (camera == null) throw new IllegalStateException("Camera unavailable");
        egl = EglBase.create();
        captureThread = SurfaceTextureHelper.create("Xabber camera", egl.getEglBaseContext());
        if (captureThread == null) throw new IllegalStateException("Camera thread unavailable");
        videoSource = factory.createVideoSource(false);
        camera.initialize(captureThread, context.getApplicationContext(), videoSource.getCapturerObserver());
        videoTrack = factory.createVideoTrack("camera", videoSource);
        videoSender = peer.addTrack(videoTrack);
        applyVideoBitrate(videoQuality);
        startCapture();
    }

    private void startCapture() {
        camera.startCapture(videoQuality.width, videoQuality.height, videoQuality.fps);
    }

    private boolean applyVideoBitrate(VideoQuality quality) {
        if (videoSender == null) return true;
        RtpParameters parameters = videoSender.getParameters();
        if (parameters.encodings.isEmpty()) return false;
        for (RtpParameters.Encoding encoding : parameters.encodings) {
            encoding.maxBitrateBps = quality.maxBitrate;
            encoding.maxFramerate = quality == VideoQuality.AUTO ? null : quality.fps;
        }
        return videoSender.setParameters(parameters);
    }

    public void setVideoQuality(VideoQuality quality, java.util.function.Consumer<Boolean> done) {
        submit(() -> {
            try {
                if (camera != null && videoTrack.enabled()) {
                    camera.changeCaptureFormat(quality.width, quality.height, quality.fps);
                }
                if (!applyVideoBitrate(quality)) {
                    if (camera != null && videoTrack.enabled()) {
                        camera.changeCaptureFormat(videoQuality.width, videoQuality.height, videoQuality.fps);
                    }
                    done.accept(false);
                    return;
                }
                videoQuality = quality;
                done.accept(true);
            } catch (RuntimeException unavailable) {
                done.accept(false);
            }
        });
    }

    public void readLinkQuality(java.util.function.Consumer<LinkQuality> done) {
        submit(() -> {
            var state = peer == null ? PeerConnection.IceConnectionState.NEW : peer.iceConnectionState();
            if (state != PeerConnection.IceConnectionState.CONNECTED
                    && state != PeerConnection.IceConnectionState.COMPLETED) {
                done.accept(linkQuality.disconnected(mediaConnected));
                return;
            }
            mediaConnected = true;
            peer.getStats(report -> submit(() -> done.accept(linkQuality.sample(report))));
        });
    }
    private final java.util.List<IceCandidate> candidates = new java.util.ArrayList<>();
    private java.util.function.Consumer<JingleReason> terminate = reason -> {};
    private boolean sent;
    private Jingle remoteDescription;
    private final java.util.List<Jingle> pendingTransport = new java.util.ArrayList<>();

    private IQ applyTransport(Jingle update, FullJid sender, String sid) {
        int index = 0;
        boolean added = false;
        for (JingleContent section : remoteDescription.getContents()) {
            StandardExtensionElement transport = ((UnknownJingleContentTransport) section.getTransport()).getStandardExtensionElement();
            for (IceCandidate candidate : JingleIceTransport.remoteCandidates(update, sender, sid,
                    section.getCreator(), section.getName(), index, transport.getAttributeValue("ufrag"),
                    transport.getAttributeValue("pwd"))) {
                added |= peer.addIceCandidate(candidate);
            }
            index++;
        }
        return added ? IQ.createResultIQ(update) : IQ.createErrorResponse(update, StanzaError.Condition.bad_request);
    }

    private boolean proceeded;
    private boolean answerReceived;
    private Runnable unregister = () -> {};

    private String gatheredDescription() {
        String[] sections = peer.getLocalDescription().description.split("\r\nm=");
        for (IceCandidate candidate : candidates) {
            int index = candidate.sdpMLineIndex + 1;
            if (index < 1 || index >= sections.length) continue;
            String line = "a=" + candidate.sdp.trim();
            if (!sections[index].contains("\r\n" + line + "\r\n") && !sections[index].endsWith("\r\n" + line))
                sections[index] = sections[index].trim() + "\r\n" + line;
        }
        return String.join("\r\nm=", sections).trim() + "\r\n";
    }

    public void start(Context context, XMPPConnection connection, FullJid responder, String sid,
                      boolean video, boolean receiving, Runnable onConnected, Runnable onEnded, Runnable onFailure) {
        worker.execute(() -> {
            try {
                PeerConnection.RTCConfiguration config = new PeerConnection.RTCConfiguration(
                        ExternalIceServices.discover(connection));
                if (closed) return;
                PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions
                        .builder(context.getApplicationContext()).createInitializationOptions());
                factory = PeerConnectionFactory.builder().setVideoEncoderFactory(new SoftwareVideoEncoderFactory())
                        .setVideoDecoderFactory(new SoftwareVideoDecoderFactory()).createPeerConnectionFactory();
                peer = factory.createPeerConnection(config, new PeerConnection.Observer() {
                    public void onIceGatheringChange(PeerConnection.IceGatheringState state) {
                        if (state == PeerConnection.IceGatheringState.COMPLETE)
                            submit(() -> {
                                if (sent) return;
                                try {
                                    String sdp = gatheredDescription();
                                    Jingle description = receiving
                                            ? JingleSessionOffer.accept(connection.getUser(), responder, sid, sdp)
                                            : JingleSessionOffer.initiate(connection.getUser(), responder, sid, sdp);
                                    connection.sendIqRequestAsync(description).onError(error -> {
                                        if (!closed) onFailure.run();
                                    });
                                    sent = true;
                                } catch (Exception failure) { onFailure.run(); }
                            });
                    }
                    public void onSignalingChange(PeerConnection.SignalingState state) {}
                    public void onIceConnectionChange(PeerConnection.IceConnectionState state) {
                        if (closed) return;
                        if (state == PeerConnection.IceConnectionState.CONNECTED
                                || state == PeerConnection.IceConnectionState.COMPLETED) onConnected.run();
                        else if (state == PeerConnection.IceConnectionState.FAILED) onFailure.run();
                    }
                    public void onIceConnectionReceivingChange(boolean receiving) {}
                    public void onIceCandidate(IceCandidate candidate) { submit(() -> candidates.add(candidate)); }
                    public void onIceCandidatesRemoved(IceCandidate[] candidates) {}
                    @Override public void onAddTrack(RtpReceiver receiver, MediaStream[] streams) {
                        MediaStreamTrack track = receiver.track();
                        if (!(track instanceof VideoTrack)) return;
                        submit(() -> {
                            if (remoteVideo != null && remoteSink != null) remoteVideo.removeSink(remoteSink);
                            remoteVideo = (VideoTrack) track;
                            if (remoteSink != null) remoteVideo.addSink(remoteSink);
                        });
                    }
                    public void onAddStream(MediaStream stream) {}
                    public void onRemoveStream(MediaStream stream) {}
                    public void onDataChannel(DataChannel channel) {}
                    public void onRenegotiationNeeded() {}
                });
                if (peer == null) throw new IllegalStateException("Could not create peer connection");
                source = factory.createAudioSource(new MediaConstraints());
                microphone = factory.createAudioTrack("microphone", source);
                microphone.setEnabled(!microphoneMuted);
                peer.addTrack(microphone);
                if (video) startCamera(context);
                terminate = reason -> {
                    if (!connection.isAuthenticated()) return;
                    try {
                        if (receiving && proceeded) connection.sendStanza(JingleInvitation.finish(responder, sid));
                        if (sent || (receiving && answerReceived)) connection.sendStanza(JingleSessionEnd.terminate(responder, sid,
                                reason));
                    } catch (org.jivesoftware.smack.SmackException.NotConnectedException disconnected) {
                        // The XMPP stream already closed.
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                };
                JingleManager manager = JingleManager.getInstanceFor(connection);
                JingleSessionHandler incoming = iq -> {
                    if (JingleSessionEnd.endsSession(iq, responder, sid)) {
                        onEnded.run();
                        return IQ.createResultIQ(iq);
                    }
                    if (iq.getAction() == JingleAction.transport_info) {
                        submit(() -> {
                            try {
                                if (remoteDescription != null) connection.sendStanza(applyTransport(iq, responder, sid));
                                // Smack dispatches IQs asynchronously. ICE candidates can reach this worker
                                // ahead of the media description for the already accepted call.
                                else if ((receiving || sent) && pendingTransport.size() < 32) pendingTransport.add(iq);
                                else connection.sendStanza(IQ.createErrorResponse(iq, StanzaError.Condition.unexpected_request));
                            } catch (Exception unavailable) { onFailure.run(); }
                        });
                        return null;
                    }
                    if (iq.getAction() != (receiving ? JingleAction.session_initiate : JingleAction.session_accept))
                        return IQ.createErrorResponse(iq, StanzaError.Condition.feature_not_implemented);
                    submit(() -> {
                        if ((!receiving && !sent) || answerReceived) {
                            try { connection.sendStanza(IQ.createErrorResponse(iq, StanzaError.Condition.unexpected_request)); }
                            catch (Exception unavailable) { onFailure.run(); }
                            return;
                        }
                        answerReceived = true;
                        (receiving ? JingleAnswer.create(peer, connection.getUser(), responder, sid, iq) : JingleAnswer.apply(peer, connection.getUser(), responder, sid, iq))
                                .whenComplete((ignored, failure) -> submit(() -> {
                                    try {
                                        if (failure == null) remoteDescription = iq;
                                        connection.sendStanza(failure == null ? IQ.createResultIQ(iq)
                                                : IQ.createErrorResponse(iq, StanzaError.Condition.bad_request));
                                        for (Jingle update : pendingTransport) {
                                            connection.sendStanza(failure == null ? applyTransport(update, responder, sid)
                                                    : IQ.createErrorResponse(update, StanzaError.Condition.unexpected_request));
                                        }
                                        pendingTransport.clear();
                                    } catch (Exception unavailable) { onFailure.run(); return; }
                                    if (failure != null) onFailure.run();
                                }));
                    });
                    return null;
                };
                manager.registerJingleSessionHandler(responder, sid, incoming);
                unregister = () -> manager.unregisterJingleSessionHandler(responder, sid, incoming);
                if (receiving) {
                    if (!closed) {
                        connection.sendStanza(JingleInvitation.proceed(responder, sid));
                        proceeded = true;
                    }
                    return;
                }
                JingleAnswer.createOffer(peer, connection.getUser(), responder, sid)
                        .whenComplete((offer, failure) -> { if (!closed && failure != null) onFailure.run(); });
            } catch (Exception failure) { if (!closed) onFailure.run(); }
        });
    }

    public void setCameraEnabled(boolean enabled, java.util.function.Consumer<Boolean> done) {
        submit(() -> {
            if (camera == null || videoTrack == null) { done.accept(false); return; }
            try {
                if (enabled) startCapture();
                else camera.stopCapture();
                videoTrack.setEnabled(enabled);
                done.accept(true);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                done.accept(false);
            } catch (RuntimeException unavailable) { done.accept(false); }
        });
    }

    public void switchCamera(java.util.function.Consumer<Boolean> done) {
        submit(() -> {
            if (camera == null) { done.accept(false); return; }
            camera.switchCamera(new CameraVideoCapturer.CameraSwitchHandler() {
                public void onCameraSwitchDone(boolean front) { done.accept(true); }
                public void onCameraSwitchError(String error) { done.accept(false); }
            });
        });
    }

    private synchronized void submit(Runnable task) {
        if (!closed) worker.execute(() -> { if (!closed) task.run(); });
    }

    @Override public void close() { close(null); }

    public synchronized void close(JingleReason reason) {
        if (closed) return;
        closed = true;
        worker.execute(() -> {
            if (reason != null) terminate.accept(reason);
            unregister.run();
            if (camera != null) {
                try { camera.stopCapture(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                camera.dispose();
            }
            if (remoteVideo != null && remoteSink != null) remoteVideo.removeSink(remoteSink);
            remoteSink = null;
            if (peer != null) peer.dispose();
            if (videoTrack != null) videoTrack.dispose();
            if (videoSource != null) videoSource.dispose();
            if (captureThread != null) captureThread.dispose();
            if (egl != null) egl.release();
            if (microphone != null) microphone.dispose();
            if (source != null) source.dispose();
            if (factory != null) factory.dispose();
        });
        worker.shutdown();
    }
}
