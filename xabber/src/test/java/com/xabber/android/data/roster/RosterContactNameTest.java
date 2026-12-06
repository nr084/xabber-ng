package com.xabber.android.data.roster;

import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class RosterContactNameTest {
    @Test
    public void distinguishesServerAddressLabelsFromCustomNames() throws Exception {
        var address = JidCreate.entityBareFrom("admin@example.org");
        assertTrue(RosterContact.isAddressLabel("admin", address));
        assertTrue(RosterContact.isAddressLabel("admin@example.org", address));
        assertFalse(RosterContact.isAddressLabel("Алексей", address));
        assertFalse(RosterContact.isAddressLabel("Administrator", address));
    }
}
