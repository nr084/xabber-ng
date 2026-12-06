/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleAction;
import org.jivesoftware.smackx.jingle.element.JingleContent;
import org.jivesoftware.smackx.jingle.element.UnknownJingleContentDescription;
import org.jivesoftware.smackx.jingle.element.UnknownJingleContentTransport;
import org.jivesoftware.smackx.jingle.provider.JingleContentDescriptionProvider;
import org.jivesoftware.smackx.jingle.provider.JingleContentProviderManager;
import org.jivesoftware.smackx.jingle.provider.JingleContentTransportProvider;
import org.jxmpp.jid.FullJid;

import java.io.IOException;
import java.util.UUID;

/** Negotiates one whole-file offer over IQ-mode XEP-0261. */
record JingleFileNegotiation(String sessionId, String contentName, String streamId,
                             int blockSize, JingleFileOffer file) {
    static final String TRANSPORT = "urn:xmpp:jingle:transports:ibb:1";
    static final int PREFERRED_BLOCK_SIZE = 4096;

    static void installProviders() {
        // Preserve the wire attributes, including IBB's stanza mode, that the stock providers omit.
        JingleContentProviderManager.addJingleContentTransportProvider(TRANSPORT,
                new JingleContentTransportProvider<UnknownJingleContentTransport>() {
                    @Override public UnknownJingleContentTransport parse(XmlPullParser parser, int depth,
                            XmlEnvironment environment) throws IOException, XmlPullParserException {
                        return new UnknownJingleContentTransport(
                                StandardExtensionElementProvider.INSTANCE.parse(parser, depth, environment));
                    }
                });
        JingleContentProviderManager.addJingleContentDescriptionProvider(JingleFileOffer.NAMESPACE,
                new JingleContentDescriptionProvider<UnknownJingleContentDescription>() {
                    @Override public UnknownJingleContentDescription parse(XmlPullParser parser, int depth,
                            XmlEnvironment environment) throws IOException, XmlPullParserException {
                        return new UnknownJingleContentDescription(
                                StandardExtensionElementProvider.INSTANCE.parse(parser, depth, environment));
                    }
                });
    }

    JingleFileNegotiation {
        requireId(sessionId);
        requireId(contentName);
        requireId(streamId);
        if (blockSize < 1 || blockSize > Short.MAX_VALUE || file == null) {
            throw new IllegalArgumentException("Invalid Jingle file negotiation");
        }
    }

    Jingle initiate(FullJid from, FullJid to) {
        return packet(from, to, JingleAction.session_initiate, blockSize);
    }

    Jingle accept(FullJid from, FullJid to) {
        return packet(from, to, JingleAction.session_accept, Math.min(blockSize, PREFERRED_BLOCK_SIZE));
    }

    static JingleFileNegotiation readOffer(Jingle message, FullJid local) {
        var sender = message.getFrom() == null ? null : message.getFrom().asFullJidIfPossible();
        if (sender == null || (message.getInitiator() != null && !sender.equals(message.getInitiator()))) {
            throw new IllegalArgumentException("Invalid file offer sender");
        }
        return read(message, local, sender, JingleAction.session_initiate, null);
    }

    int readAcceptance(Jingle message, FullJid local, FullJid peer) {
        if ((message.getResponder() != null && !peer.equals(message.getResponder()))
                || (message.getInitiator() != null && !local.equals(message.getInitiator()))) {
            throw new IllegalArgumentException("Invalid file offer responder");
        }
        var agreed = read(message, local, peer, JingleAction.session_accept, file);
        if (!sessionId.equals(agreed.sessionId) || !contentName.equals(agreed.contentName)
                || !streamId.equals(agreed.streamId) || agreed.blockSize > blockSize
                || !file.equals(agreed.file)) {
            throw new IllegalArgumentException("Acceptance changed the offered file or transport");
        }
        return agreed.blockSize;
    }

    private Jingle packet(FullJid from, FullJid to, JingleAction action, int block) {
        boolean accepting = action == JingleAction.session_accept;
        var transport = StandardExtensionElement.builder("transport", TRANSPORT)
                .addAttribute("sid", streamId).addAttribute("block-size", Integer.toString(block))
                .addAttribute("stanza", "iq").build();
        var content = JingleContent.getBuilder()
                .setName(contentName).setCreator(JingleContent.Creator.initiator)
                .setSenders(JingleContent.Senders.initiator)
                .setDescription(new UnknownJingleContentDescription(file.description()))
                .setTransport(new UnknownJingleContentTransport(transport)).build();
        var builder = Jingle.builder(UUID.randomUUID().toString()).setSessionId(sessionId)
                .setAction(action).addJingleContent(content);
        if (accepting) builder.setResponder(from);
        else builder.setInitiator(from);
        Jingle stanza = builder.build();
        stanza.setTo(to);
        stanza.setType(IQ.Type.set);
        return stanza;
    }

    private static JingleFileNegotiation read(Jingle message, FullJid local, FullJid peer,
                                               JingleAction action, JingleFileOffer inherited) {
        if (message.getAction() != action || message.getType() != IQ.Type.set
                || !peer.equals(message.getFrom()) || !local.equals(message.getTo())
                || message.getContents().size() != 1) {
            throw new IllegalArgumentException("Unexpected file negotiation stanza");
        }
        var content = message.getSoleContentOrThrow();
        if (content.getCreator() != JingleContent.Creator.initiator
                || content.getSenders() != JingleContent.Senders.initiator
                || !(content.getTransport() instanceof UnknownJingleContentTransport transport)) {
            throw new IllegalArgumentException("Unsupported file negotiation content");
        }
        var fields = transport.getStandardExtensionElement();
        String stanza = fields.getAttributeValue("stanza");
        if (!TRANSPORT.equals(fields.getNamespace()) || (stanza != null && !stanza.equals("iq"))) {
            throw new IllegalArgumentException("Unsupported file transport");
        }
        JingleFileOffer file = inherited;
        if (content.getDescription() instanceof UnknownJingleContentDescription description) {
            file = JingleFileOffer.parse(description.getStandardExtensionElement());
        } else if (content.getDescription() != null || inherited == null) {
            throw new IllegalArgumentException("Unsupported file description");
        }
        return new JingleFileNegotiation(message.getSid(), content.getName(), fields.getAttributeValue("sid"),
                Integer.parseInt(fields.getAttributeValue("block-size")), file);
    }

    private static void requireId(String id) {
        if (id == null || id.isBlank() || id.length() > 256) {
            throw new IllegalArgumentException("Invalid Jingle identifier");
        }
    }
}
