package com.enzonic.home.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.builtins.serializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class StoreTest {
    private val folder = Files.createTempDirectory("store").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = File(folder, "value.json")

    @After fun close() {
        scope.cancel()
        folder.deleteRecursively()
    }

    private fun store() = Store(file, Double.serializer(), 0.0, scope)

    private fun await(check: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!check() && System.currentTimeMillis() < until) Thread.sleep(10)
        assertTrue(check())
    }

    @Test fun aDamagedFileIsSetAsideAndTheDefaultUsed() {
        file.writeText("not a number")
        assertEquals(0.0, store().value, 0.0)
        assertEquals("not a number", File(folder, "value.json.bad").readText())
    }

    @Test fun flushWritesAtOnceAndSaysWhenItCannot() {
        val store = store()
        store.update { 2.0 }
        assertTrue(store.flush())
        assertEquals("2.0", file.readText())
        store.update { Double.NaN }
        assertEquals(false, store.flush())
        assertEquals("2.0", file.readText())
    }

    @Test fun aValueThatCannotBeWrittenDoesNotStopLaterOnes() {
        val store = store()
        store.update { 1.0 }
        await { file.exists() && file.readText() == "1.0" }
        store.update { Double.NaN }
        Thread.sleep(100)
        assertEquals("1.0", file.readText())
        store.update { 2.0 }
        await { file.readText() == "2.0" }
    }

    @Test fun updatesAtOnceAllCount() {
        val store = store()
        List(8) { Thread { repeat(100) { store.update { n -> n + 1 } } } }.onEach { it.start() }.forEach { it.join() }
        assertEquals(800.0, store.value, 0.0)
        await { file.exists() && file.readText() == "800.0" }
    }
}
