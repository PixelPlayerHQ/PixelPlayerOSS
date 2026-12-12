package com.lostf1sh.pixelplayeross.data.service.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.lostf1sh.pixelplayeross.data.stream.AudioStreamResolver
import java.io.IOException

internal const val AUDIO_STREAM_SCHEME = "audiostream"

@OptIn(UnstableApi::class)
internal suspend fun resolveAudioStreamDataSpec(
    dataSpec: DataSpec,
    resolver: AudioStreamResolver,
): DataSpec {
    val uri = dataSpec.uri
    if (uri.scheme != AUDIO_STREAM_SCHEME) return dataSpec
    val streamId = uri.host?.takeIf(String::isNotBlank)
        ?: uri.pathSegments.firstOrNull()?.takeIf(String::isNotBlank)
        ?: throw IOException("Audio stream URI is missing its stream ID")
    val resolved = resolver.resolve(streamId)
    return dataSpec.buildUpon()
        .setUri(resolved.url)
        .setHttpRequestHeaders(dataSpec.httpRequestHeaders + resolved.headers)
        .build()
}

@UnstableApi
internal class RetryAudioStreamOnForbiddenDataSource(
    private val delegate: DataSource,
) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) {
        delegate.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        return try {
            delegate.open(dataSpec)
        } catch (error: IOException) {
            if (dataSpec.uri.scheme != AUDIO_STREAM_SCHEME || !error.isHttpForbidden()) {
                throw error
            }
            delegate.close()
            delegate.open(dataSpec)
        }
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate.read(buffer, offset, length)

    override fun getUri() = delegate.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    @Throws(IOException::class)
    override fun close() = delegate.close()

    private fun IOException.isHttpForbidden(): Boolean {
        var cause: Throwable? = this
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 403) {
                return true
            }
            cause = cause.cause
        }
        return false
    }
}
