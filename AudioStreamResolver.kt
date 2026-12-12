package com.lostf1sh.pixelplayeross.data.stream

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

data class ResolvedAudioStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

interface AudioStreamResolver {
    suspend fun resolve(streamId: String): ResolvedAudioStream
}

/** Accepts a YouTube video ID or a full stream page URL. */
class NewPipeAudioStreamResolver : AudioStreamResolver {
    override suspend fun resolve(streamId: String): ResolvedAudioStream =
        withContext(Dispatchers.IO) {
            require(streamId.isNotBlank()) { "Audio stream ID cannot be blank" }
            val pageUrl = if (streamId.startsWith("https://")) {
                streamId
            } else {
                "https://www.youtube.com/watch?v=$streamId"
            }
            val best = StreamInfo.getInfo(pageUrl).audioStreams
                .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                .maxByOrNull { if (it.averageBitrate > 0) it.averageBitrate * 1000 else it.bitrate }
                ?: throw IOException("No playable audio stream for $streamId")
            ResolvedAudioStream(url = best.content)
        }
}

class LocalHttpAudioStreamResolver(
    baseUrl: String,
    private val headers: Map<String, String> = emptyMap(),
) : AudioStreamResolver {
    private val baseUrl = baseUrl.trimEnd('/')

    init {
        val uri = URI(this.baseUrl)
        require(uri.scheme in setOf("http", "https") && !uri.rawAuthority.isNullOrBlank()) {
            "Audio stream base URL must be an absolute HTTP(S) URL"
        }
        require(uri.rawQuery == null && uri.rawFragment == null) {
            "Audio stream base URL cannot include a query or fragment"
        }
    }

    override suspend fun resolve(streamId: String): ResolvedAudioStream {
        require(streamId.isNotBlank()) { "Audio stream ID cannot be blank" }
        val encodedId = URLEncoder.encode(streamId, "UTF-8").replace("+", "%20")
        return ResolvedAudioStream(
            url = "$baseUrl/$encodedId",
            headers = headers.toMap(),
        )
    }
}
