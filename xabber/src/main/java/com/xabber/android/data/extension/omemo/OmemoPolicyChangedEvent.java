/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;

public final class OmemoPolicyChangedEvent {
    public final AccountJid account;
    public final UserJid user;
    public OmemoPolicyChangedEvent(AccountJid account,UserJid user) { this.account=account;this.user=user; }
}
