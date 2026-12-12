package com.xabber.android.ui.helper;

import androidx.annotation.ColorRes;
import com.xabber.android.R;
import com.xabber.android.data.message.MessageEncryption;

public final class EncryptionColors {
    private EncryptionColors() {}

    @ColorRes public static int forProtocol(MessageEncryption protocol, boolean dark) {
        if (protocol == null) return dark ? R.color.ng_security_gray_dark : R.color.ng_security_gray;
        return switch (protocol) {
            case OTR -> dark ? R.color.ng_security_burgundy_dark : R.color.ng_security_burgundy;
            case OMEMO -> dark ? R.color.ng_security_yellow_dark : R.color.ng_security_yellow;
            case OMEMO_2 -> dark ? R.color.ng_security_omemo2_dark : R.color.ng_security_omemo2;
            case OMEMO_2_PQ -> dark ? R.color.ng_security_pq_dark : R.color.ng_security_pq;
        };
    }
}
