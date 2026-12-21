package top.kagg886.pmf2.util.http

import kotlin.test.Test

class PlatformHttpEngineTest {
    @Test
    fun createAndCloseDefaultHttpClient() {
        val client = HttpClient()
        client.close()
    }
}
