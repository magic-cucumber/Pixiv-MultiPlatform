package top.kagg886.pmf2.util

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class UtilTest {
    @Serializable
    private data class DurationHolder(
        @Serializable(with = DurationAsMillsSerializer::class)
        val duration: Duration,
    )

    @Test
    fun toFixedFormatsNumbers() {
        assertEquals("1.23", 1.234.toFixed(2))
        assertEquals("1.24", 1.239.toFixed(2))
        assertEquals("-1.24", (-1.239).toFixed(2))
        assertEquals("1.000", 1.toFixed(3))
        assertEquals("2", 1.6.toFixed(0))
        assertFailsWith<IllegalArgumentException> { 1.0.toFixed(-1) }
    }

    @Test
    fun durationSerializerRoundTrips() {
        val original = DurationHolder(duration = 2.seconds + 500.milliseconds)
        val encoded = Json.encodeToString(DurationHolder.serializer(), original)
        val decoded = Json.decodeFromString(DurationHolder.serializer(), encoded)
        assertEquals(original, decoded)
    }
}
