// SPDX-License-Identifier: GPL-3.0-only
package com.xabber.android.data.extension.omemo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import omemo2.DeviceList;
import omemo2.Omemo2;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.assertEquals;

@RunWith(AndroidJUnit4.class)
public class Omemo2BindingTest {
    @Test public void readsPepDeviceListThroughNativeBinding() throws Exception {
        DeviceList devices = Omemo2.parseDeviceList(
                "<devices xmlns='urn:xmpp:omemo:2'><device id='42'/><device id='2147483647'/></devices>");
        assertEquals(2, devices.count());
        assertEquals(42, devices.id(0));
        assertEquals(2147483647L, devices.id(1));
    }
}
