package com.xabber.android.data.extension.mam;

import org.jivesoftware.smack.packet.Stanza;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Archive IDs are metadata from authenticated MAM results, never peer-supplied XML. */
public final class ArchivedHelper {
    private static final Map<Stanza, ArchiveIdentity> identities =
            Collections.synchronizedMap(new WeakHashMap<>());
    private ArchivedHelper() { }

    static void attachVerifiedResult(Stanza stanza, String id, String archive) {
        if (stanza != null && id != null && !id.isEmpty()) {
            identities.put(stanza, new ArchiveIdentity(id, archive));
        }
    }

    public static String getArchivedId(Stanza stanza) {
        ArchiveIdentity identity = identities.get(stanza);
        return identity == null ? null : identity.id;
    }

    public static String getArchivedBy(Stanza stanza) {
        ArchiveIdentity identity = identities.get(stanza);
        return identity == null ? null : identity.archive;
    }

    private static final class ArchiveIdentity {
        final String id, archive;
        ArchiveIdentity(String id, String archive) { this.id = id; this.archive = archive; }
    }
}
