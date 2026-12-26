package com.xabber.android.data.connection;

import org.junit.Test;
import static org.junit.Assert.*;

public class AttemptDeadlineTest {
    @Test public void inProgress() { assertFalse(AttemptDeadline.expired(100, 60099, true, false, false)); }
    @Test public void deadline() { assertTrue(AttemptDeadline.expired(100, 60100, true, false, false)); }
    @Test public void afterSleep() { assertTrue(AttemptDeadline.expired(100, 3600000, true, false, false)); }
    @Test public void online() { assertFalse(AttemptDeadline.expired(100, 90000, true, false, true)); }
    @Test public void cancelled() { assertFalse(AttemptDeadline.expired(100, 90000, true, true, false)); }
    @Test public void completed() { assertFalse(AttemptDeadline.expired(100, 90000, false, false, false)); }
    @Test public void newAttempt() { assertFalse(AttemptDeadline.expired(90000, 90001, true, false, false)); }
}
