// SPDX-License-Identifier: GPL-3.0-only
package com.xabber.android.data.extension.omemo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.ArchiveMode;
import com.xabber.android.data.account.StatusMode;
import com.xabber.android.data.connection.ProxyType;
import com.xabber.android.data.connection.TLSMode;

import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.jid.parts.Localpart;
import org.jxmpp.jid.parts.Resourcepart;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.UUID;

import static org.junit.Assert.assertThrows;

@RunWith(AndroidJUnit4.class)
public class OmemoAccountReaddTest {
    @Test
    public void removingAccountReleasesOwnershipBeforeSameAddressIsReadded() throws Exception {
        Localpart user = Localpart.from("qa-" + UUID.randomUUID());
        AccountItem oldAccount = account(user, "old");
        AccountItem newAccount = account(user, "new");
        OmemoSessions sessions = OmemoSessions.getInstance();
        try {
            sessions.attach(oldAccount, oldAccount.getConnection());
            assertThrows(IOException.class, () -> sessions.attach(newAccount, newAccount.getConnection()));

            var oldConnection = oldAccount.getConnection();
            oldAccount.retire();
            sessions.onAccountRemoved(oldAccount);
            sessions.attach(newAccount, newAccount.getConnection());

            assertThrows(IOException.class, () -> sessions.attach(oldAccount, oldConnection));
            sessions.attach(newAccount, newAccount.getConnection());
        } finally {
            oldAccount.retire();
            sessions.onAccountRemoved(oldAccount);
            newAccount.retire();
            sessions.onAccountRemoved(newAccount);
        }
    }

    private AccountItem account(Localpart user, String resource) throws Exception {
        return new AccountItem(false, "", 5222, JidCreate.domainBareFrom("fixture.invalid"),
                user, Resourcepart.from(resource), false, "", null, null, 0, 0, false, 0,
                0, StatusMode.available, "", false, true, TLSMode.required, false,
                ProxyType.none, "", 0, "", "", false, null, null, ArchiveMode.local, false);
    }
}
