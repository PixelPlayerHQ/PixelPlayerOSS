package com.lostf1sh.pixelplayeross.data.stream

import java.net.URI
import java.net.URLEncoder

data class ResolvedAudioStream(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

interface AudioStreamResolver {
    suspend fun resolve(streamId: String): ResolvedAudioStream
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
