package com.xabber.android.service;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import java.util.UUID;
import static org.junit.Assert.*;

public class AttachmentFileNameTest {
    @Test public void repeatedNameKeepsDisplayNameAndBothFiles() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = UUID.randomUUID() + "-отчёт.txt";
        File first = AttachmentStorage.createFile(context, name);
        try {
            Files.write(first.toPath(), new byte[]{1});
            File second = AttachmentStorage.createFile(context, name);
            try {
                Files.write(second.toPath(), new byte[]{2});
                assertEquals(name, second.getName());
                assertNotEquals(first, second);
                assertArrayEquals(new byte[]{1}, Files.readAllBytes(first.toPath()));
                assertArrayEquals(new byte[]{2}, Files.readAllBytes(second.toPath()));
            } finally {
                Files.delete(second.toPath());
                Files.delete(second.getParentFile().toPath());
            }
        } finally {
            Files.delete(first.toPath());
        }
    }
}
