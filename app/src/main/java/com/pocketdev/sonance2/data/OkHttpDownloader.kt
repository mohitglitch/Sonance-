package com.pocketdev.sonance2.data

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Standard OkHttp-backed [Downloader] implementation for NewPipeExtractor.
 */
class OkHttpDownloader private constructor(
    private val client: OkHttpClient
) : Downloader() {

    companion object {
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        @Volatile
        private var instance: OkHttpDownloader? = null

        fun init(
            client: OkHttpClient = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .build()
        ): OkHttpDownloader {
            return instance ?: synchronized(this) {
                instance ?: OkHttpDownloader(client).also { instance = it }
            }
        }

        fun getInstance(): OkHttpDownloader =
            instance ?: init()
    }

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBody = when {
            dataToSend != null -> {
                val contentType = headers.entries
                    .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                    ?.value
                    ?.firstOrNull()
                    ?: "application/json; charset=utf-8"
                dataToSend.toRequestBody(contentType.toMediaTypeOrNull())
            }
            httpMethod.equals("POST", ignoreCase = true) ||
                httpMethod.equals("PUT", ignoreCase = true) -> {
                ByteArray(0).toRequestBody(null)
            }
            else -> null
        }

        val okBuilder = okhttp3.Request.Builder()
            .url(url)
            .method(httpMethod, requestBody)

        var hasUserAgent = false
        for ((key, values) in headers) {
            if (key.equals("User-Agent", ignoreCase = true)) {
                hasUserAgent = true
            }
            okBuilder.removeHeader(key)
            for (value in values) {
                okBuilder.addHeader(key, value)
            }
        }
        if (!hasUserAgent) {
            okBuilder.addHeader("User-Agent", DEFAULT_USER_AGENT)
        }

        client.newCall(okBuilder.build()).execute().use { okResponse ->
            if (okResponse.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val bodyString = okResponse.body?.string().orEmpty()
            return Response(
                okResponse.code,
                okResponse.message,
                okResponse.headers.toMultimap(),
                bodyString,
                okResponse.request.url.toString()
            )
        }
    }
}
