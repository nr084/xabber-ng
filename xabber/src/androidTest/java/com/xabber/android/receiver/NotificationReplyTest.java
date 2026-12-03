package com.xabber.android.receiver;

import android.content.Intent;
import android.os.Bundle;
import androidx.core.app.RemoteInput;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.xabber.android.data.notification.Action;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class NotificationReplyTest {
    @Test public void extractsSystemReplyAndIgnoresMissingInput() {
        Intent intent = new Intent("ACTION_REPLY");
        assertNull(NotificationReceiver.createAction(intent));
        String key = NotificationReceiver.KEY_REPLY_TEXT;
        RemoteInput[] inputs = {new RemoteInput.Builder(key).build()};
        Bundle result = new Bundle();
        result.putCharSequence(key, "  ");
        RemoteInput.addResultsToIntent(inputs, intent, result);
        assertNull(NotificationReceiver.createAction(intent));
        String message = " Привет из шторки 🌍 ";
        result.putCharSequence(key, message);
        RemoteInput.addResultsToIntent(inputs, intent, result);
        Action action = NotificationReceiver.createAction(intent);
        assertEquals(Action.ActionType.reply, action.getActionType());
        assertEquals(message, action.getReplyText().toString());
    }
}
