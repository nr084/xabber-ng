package com.xabber.android.data.roster;

import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.vcard.VCardManager;
import org.jxmpp.jid.Jid;
import org.junit.Test;
import java.util.Map;
import static org.junit.Assert.assertEquals;

public class ContactDisplayNameTest {
    @Test
    @SuppressWarnings("unchecked")
    public void usesVCardNameForLoginButKeepsRosterAlias() throws Exception {
        var field = VCardManager.class.getDeclaredField("names");
        field.setAccessible(true);
        var names = (Map<Jid, StructuredName>) field.get(VCardManager.getInstance());
        var account = AccountJid.from("name-check@example.org/android");
        var user = UserJid.from("admin@profile-test.example.org");
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            RosterContact contact = RosterContact.getRosterContact(account, user, "admin");
            assertEquals("admin", contact.getName());
            names.put(user.getBareJid(), new StructuredName(null, "Алексей", null, null, null));
            try {
                assertEquals("Алексей", contact.getName());
                contact.setName("Рабочий контакт");
                assertEquals("Рабочий контакт", contact.getName());
            } finally {
                names.remove(user.getBareJid());
            }
        });
    }
}
