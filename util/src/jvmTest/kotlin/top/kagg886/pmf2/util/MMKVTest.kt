package top.kagg886.pmf2.util

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import top.kagg886.mkmb.MMKV
import top.kagg886.mkmb.ext.flow
import top.kagg886.mkmb.ext.get
import top.kagg886.mkmb.ext.mmkvWithID
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class MMKVTest {
    private val testDir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY.resolve("pmf2-mmkv-test")

    @BeforeTest
    fun setup() {
        initializeMMKV(testDir)
    }

    @Test
    fun typedReadWriteAndTypeAssertion() {
        val kv = MMKV.mmkvWithID("pmf2-test-type-assertion")
        try {
            assertNull(kv.get<Int>("intKey"))
            assertEquals(7, kv.get("intKey", 7))

            kv.set("intKey", 42)
            kv.set("stringKey", "hello")
            kv.set("boolKey", true)
            kv.set("listKey", listOf("a", "b", "c"))

            assertEquals(42, kv.get<Int>("intKey"))
            assertEquals("hello", kv.get<String>("stringKey"))
            assertEquals(true, kv.get<Boolean>("boolKey"))
            assertEquals(listOf("a", "b", "c"), kv.get<List<String>>("listKey"))

            assertFailsWith<IllegalStateException> {
                kv.get<String>("intKey")
            }
        } finally {
            kv.destroy()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun flowEmitsInitialAndSubsequentUpdates() = runTest {
        val kv = MMKV.mmkvWithID("pmf2-test-flow")
        try {
            val collected = async {
                kv.flow<String>("msg", "init").take(3).toList()
            }
            runCurrent()

            kv.set("msg", "first")
            kv.set("msg", "second")

            assertEquals(listOf("init", "first", "second"), collected.await())
        } finally {
            kv.destroy()
        }
    }
}
