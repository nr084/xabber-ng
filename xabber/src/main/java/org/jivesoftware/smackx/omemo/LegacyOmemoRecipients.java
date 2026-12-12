package org.jivesoftware.smackx.omemo;

import java.io.IOException;
import java.util.Set;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smackx.omemo.exceptions.CryptoFailedException;
import org.jivesoftware.smackx.omemo.exceptions.UndecidedOmemoIdentityException;
import org.jivesoftware.smackx.omemo.internal.OmemoDevice;

/** Bridges the legacy Smack API without modifying its published device list or ratchet. */
public final class LegacyOmemoRecipients {
    private LegacyOmemoRecipients() {}

    public static OmemoMessage.Sent encrypt(OmemoManager manager, Set<OmemoDevice> recipients, String body)
            throws SmackException.NotLoggedInException, SmackException.NotConnectedException,
            SmackException.NoResponseException, CryptoFailedException, UndecidedOmemoIdentityException,
            InterruptedException, IOException {
        return OmemoService.getInstance().createOmemoMessage(
                new OmemoManager.LoggedInOmemoManager(manager), recipients, body);
    }
}
