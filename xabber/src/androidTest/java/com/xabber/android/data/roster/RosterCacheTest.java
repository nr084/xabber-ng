package com.xabber.android.data.roster;

import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import org.junit.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class RosterCacheTest {
    @Test
    public void changingTwoContactsKeepsOtherCachedContacts() throws Exception {
        String accountAddress = "roster-" + UUID.randomUUID() + "@example.org";
        AccountJid account = AccountJid.from(accountAddress + "/android");
        RosterContact first = contact(account, "first", "First");
        RosterContact second = contact(account, "second", "Second");
        RosterContact third = contact(account, "third", "Third");
        MessageDatabaseManager.getInstance().getNewBackgroundRealm().close();

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                RosterCacheManager.saveContacts(Arrays.asList(first, second, third));
                first.setName("Updated first");
                second.setName("Updated second");
                RosterCacheManager.saveContacts(Arrays.asList(first, second));
                long count = RosterCacheManager.loadContacts().stream()
                        .filter(contact -> accountAddress.equals(contact.getAccount())).count();
                assertEquals(3L, count);
            } finally {
                RosterCacheManager.removeContacts(account);
            }
        });
    }

    private static RosterContact contact(AccountJid account, String localpart, String name) throws Exception {
        return RosterContact.getRosterContact(account, UserJid.from(localpart + "@example.org"), name);
    }
}
