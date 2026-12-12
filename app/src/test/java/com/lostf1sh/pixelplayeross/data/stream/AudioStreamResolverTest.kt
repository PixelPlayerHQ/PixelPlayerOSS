package com.lostf1sh.pixelplayeross.data.stream

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class AudioStreamResolverTest {
    @Test
    fun `local resolver maps id to configured endpoint and returns headers`() = runTest {
        val resolver = LocalHttpAudioStreamResolver(
            baseUrl = "http://127.0.0.1:8080/stream/",
            headers = mapOf("X-Local-Token" to "test-token"),
        )

        val resolved = resolver.resolve("track id/1")

        assertThat(resolved.url).isEqualTo("http://127.0.0.1:8080/stream/track%20id%2F1")
        assertThat(resolved.headers).containsExactly("X-Local-Token", "test-token")
    }

    @Test
    fun `resolver rejects non-http base urls`() {
        assertThrows<IllegalArgumentException> {
            LocalHttpAudioStreamResolver("file:///tmp/streams")
        }
    }
}
