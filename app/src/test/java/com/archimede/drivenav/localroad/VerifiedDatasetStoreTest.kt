package com.archimede.drivenav.localroad

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VerifiedDatasetStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private fun hash(b: ByteArray) = Integrity.sha256(b.inputStream(), b.size.toLong())
    @Test fun installActivateRollbackAndRejectCorruption() {
        val root = folder.root.toPath()
        val store = VerifiedDatasetStore(root)
        val a = byteArrayOf(1,2,3); val b = byteArrayOf(4,5,6)
        val ha = hash(a); val hb = hash(b)
        store.install(a.inputStream(),ha,3) {}
        assertNull(store.active(ha,3))
        store.activate(ha,3) {}
        try { store.install(b.inputStream(),ha,3) {}; fail() } catch (_: IllegalArgumentException) {}
        assertNotNull(store.active(ha,3))
        store.install(b.inputStream(),hb,3) {}
        try { store.activate(hb,3) { error("invalid schema") }; fail() } catch (_: IllegalStateException) {}
        assertNotNull(store.active(ha,3))
        store.activate(hb,3) {}
        assertNotNull(store.active(hb,3))
        store.activate(ha,3) {}
        assertArrayEquals(a,Files.readAllBytes(store.active(ha,3)!!))
        Files.write(root.resolve("$ha.sqlite"),b)
        try { store.active(ha,3); fail() } catch (_: IllegalArgumentException) {}
    }
    @Test fun rejectOversizeAndMutatingValidator() {
        val store = VerifiedDatasetStore(folder.root.toPath())
        val a = byteArrayOf(1,2,3); val h = hash(a)
        try { store.install(a.inputStream(),h,2) {}; fail() } catch (_: IllegalArgumentException) {}
        try { store.install(a.inputStream(),h,3) { Files.write(it,byteArrayOf(9)) }; fail() }
        catch (_: IllegalArgumentException) {}
        assertFalse(Files.exists(folder.root.toPath().resolve("$h.sqlite")))
        assertEquals(0,folder.root.listFiles()!!.size)
    }
}
