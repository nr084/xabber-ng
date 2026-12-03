/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.message;

import org.junit.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class SerialExecutorTest {
    @Test public void concurrentPoolNeverOverlapsOneChatsSendsAndKeepsOrder() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(4);
        try {
            SerialExecutor queue=new SerialExecutor(pool);
            CountDownLatch finished=new CountDownLatch(100);
            AtomicInteger active=new AtomicInteger(),maximum=new AtomicInteger();
            List<Integer> observed=Collections.synchronizedList(new ArrayList<>());
            for(int i=0;i<100;i++) {
                final int id=i;
                queue.execute(()->{
                    int count=active.incrementAndGet();maximum.accumulateAndGet(count,Math::max);
                    Thread.yield();observed.add(id);active.decrementAndGet();finished.countDown();
                });
            }
            assertTrue("Send queue did not drain",finished.await(5,TimeUnit.SECONDS));
            assertEquals(1,maximum.get());
            for(int i=0;i<100;i++)assertEquals(i,observed.get(i).intValue());
        } finally {pool.shutdownNow();}
    }
    @Test public void requestAddedDuringAnActiveSendIsNotLost() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            SerialExecutor queue=new SerialExecutor(pool);
            CountDownLatch started=new CountDownLatch(1),release=new CountDownLatch(1),finished=new CountDownLatch(1);
            queue.execute(()->{started.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            assertTrue(started.await(5,TimeUnit.SECONDS));
            queue.execute(finished::countDown);
            assertEquals(1,finished.getCount());
            release.countDown();assertTrue(finished.await(5,TimeUnit.SECONDS));
        } finally {pool.shutdownNow();}
    }
}
