package com.lostf1sh.pixelplayeross.data.service.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.stream.AudioStreamResolver
import com.lostf1sh.pixelplayeross.data.stream.ResolvedAudioStream
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@OptIn(UnstableApi::class)
class AudioStreamDataSourceTest {
    @Test
    fun `resolver replaces stream uri and adds returned headers`() = runTest {
        val original = dataSpec("audiostream://track-1")
        val resolver = object : AudioStreamResolver {
            override suspend fun resolve(streamId: String): ResolvedAudioStream {
                assertThat(streamId).isEqualTo("track-1")
                return ResolvedAudioStream(
                    url = "http://127.0.0.1:8080/stream/track-1",
                    headers = mapOf("Authorization" to "Bearer local"),
                )
            }
        }

        val resolved = resolveAudioStreamDataSpec(original, resolver)

        assertThat(resolved.uri.toString()).isEqualTo("http://127.0.0.1:8080/stream/track-1")
        assertThat(resolved.httpRequestHeaders).containsEntry("Authorization", "Bearer local")
        assertThat(original.uri.toString()).isEqualTo("audiostream://track-1")
    }

    @Test
    fun `403 causes exactly one fresh data source open`() {
        val delegate = ScriptedDataSource(responseCodes = listOf(403))

        assertThat(RetryAudioStreamOnForbiddenDataSource(delegate).open(dataSpec("audiostream://track-1")))
            .isEqualTo(1L)
        assertThat(delegate.openCalls).isEqualTo(2)
    }

    @Test
    fun `second 403 is surfaced without another refresh`() {
        val delegate = ScriptedDataSource(responseCodes = listOf(403, 403, 403))

        assertThrows<HttpDataSource.InvalidResponseCodeException> {
            RetryAudioStreamOnForbiddenDataSource(delegate).open(dataSpec("audiostream://track-1"))
        }

        assertThat(delegate.openCalls).isEqualTo(2)
    }

    @Test
    fun `non 403 response is not retried`() {
        val delegate = ScriptedDataSource(responseCodes = listOf(401))

        assertThrows<HttpDataSource.InvalidResponseCodeException> {
            RetryAudioStreamOnForbiddenDataSource(delegate).open(dataSpec("audiostream://track-1"))
        }

        assertThat(delegate.openCalls).isEqualTo(1)
    }

    @Test
    fun `403 for a regular http source is not retried`() {
        val delegate = ScriptedDataSource(responseCodes = listOf(403))

        assertThrows<HttpDataSource.InvalidResponseCodeException> {
            RetryAudioStreamOnForbiddenDataSource(delegate).open(dataSpec("https://example.test/audio"))
        }

        assertThat(delegate.openCalls).isEqualTo(1)
    }

    private fun dataSpec(uri: String): DataSpec =
        DataSpec.Builder().setUri(Uri.parse(uri)).build()

    private class ScriptedDataSource(
        private val responseCodes: List<Int>,
    ) : DataSource {
        var openCalls = 0
            private set
        private var uri: Uri? = null

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long {
            openCalls += 1
            uri = dataSpec.uri
            responseCodes.getOrNull(openCalls - 1)?.let { code ->
                throw HttpDataSource.InvalidResponseCodeException(
                    code,
                    "test response",
                    emptyMap(),
                    dataSpec,
                    null,
                )
            }
            return 1L
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = -1

        override fun getUri(): Uri? = uri

        override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()

        override fun close() = Unit
    }
}
