package com.atakmap.android.tfr.plugin.core.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;

public class AtomicFilesTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    /** The device went off between the two renames of a write: the copy before it counts. */
    @Test
    public void anInterruptedWriteKeepsThePreviousVersion() throws Exception {
        File f = new File(tmp.getRoot(), "notices.json");
        assertNull(AtomicFiles.read(f, 100));
        AtomicFiles.write(f, new byte[] { 1 });
        AtomicFiles.write(f, new byte[] { 2 });
        assertArrayEquals(new byte[] { 2 }, AtomicFiles.read(f, 100));
        assertTrue(f.delete());
        assertArrayEquals(new byte[] { 1 }, AtomicFiles.read(f, 100));
        AtomicFiles.write(f, new byte[] { 3 });
        assertArrayEquals(new byte[] { 3 }, AtomicFiles.read(f, 100));
    }

    /** A file that is damaged again and again must not fill the device. */
    @Test
    public void onlyTheNewestDamagedCopyIsKept() throws Exception {
        File f = new File(tmp.getRoot(), "uk-0.dat"), other = new File(tmp.getRoot(), "uk-1.dat");
        AtomicFiles.write(other, new byte[] { 9 });
        AtomicFiles.quarantine(other, 1);
        for (int i = 1; i <= 5; i++) {
            AtomicFiles.write(f, new byte[] { (byte) i });
            AtomicFiles.quarantine(f, 1000 + i);
        }
        int n = 0;
        for (String s : tmp.getRoot().list())
            if (s.contains(".corrupt-"))
                n++;
        assertEquals(2, n);
        assertTrue(new File(tmp.getRoot(), "uk-0.dat.corrupt-1005").isFile());
    }
}
