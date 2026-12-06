package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Open;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.impl.JidCreate;

import java.io.IOException;
import java.util.Base64;

import static org.junit.Assert.*;

public class IbbFileRouterTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final FullJid local = JidCreate.entityFullFromOrThrowUnchecked("local@example.test/phone");
    private final FullJid first = JidCreate.entityFullFromOrThrowUnchecked("peer@example.test/first");
    private final FullJid second = JidCreate.entityFullFromOrThrowUnchecked("peer@example.test/second");

    @Test public void associatesIdenticalStreamIdsWithTheirExactResources() throws Exception {
        var router = new IbbFileRouter();
        var file = new JingleFileOffer("data", null, 0, Base64.getEncoder().encodeToString(new byte[32]));
        var negotiation = new JingleFileNegotiation("id", "file", "stream", 32, file);
        var target = folder.getRoot().toPath();
        router.accept(local, first, negotiation, target.resolve("first"));
        assertThrows(IOException.class, () -> router.accept(local, first, negotiation, target.resolve("duplicate")));
        assertNull(router.route(open(second)));
        router.accept(local, second, negotiation, target.resolve("second"));
        assertEquals(IQ.Type.result, router.route(open(second)).getType());
        assertEquals(IQ.Type.result, router.route(open(first)).getType());
        router.remove(first, "stream");
        router.remove(second, "stream");
        assertNull(router.route(open(first)));
        assertEquals(0, folder.getRoot().list().length);
    }

    private Open open(FullJid from) {
        var request = new Open("stream", 32);
        request.setType(IQ.Type.set);
        request.setFrom(from);
        request.setTo(local);
        return request;
    }
}
