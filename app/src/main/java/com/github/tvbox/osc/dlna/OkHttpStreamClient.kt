package com.github.tvbox.osc.dlna

import okhttp3.Call
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.fourthline.cling.model.message.StreamRequestMessage
import org.fourthline.cling.model.message.StreamResponseMessage
import org.fourthline.cling.model.message.UpnpHeaders
import org.fourthline.cling.model.message.UpnpResponse
import org.fourthline.cling.transport.spi.AbstractStreamClient
import org.fourthline.cling.transport.spi.AbstractStreamClientConfiguration
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

open class OkHttpStreamClient(configuration: Configuration) :
    AbstractStreamClient<OkHttpStreamClient.Configuration, Call>() {

    private val config: Configuration = configuration
    private val httpClient: OkHttpClient

    init {
        val timeout = configuration.timeoutSeconds + 5
        httpClient = OkHttpClient.Builder()
            .connectTimeout(timeout.toLong(), TimeUnit.SECONDS)
            .readTimeout(timeout.toLong(), TimeUnit.SECONDS)
            .build()
    }

    override fun getConfiguration(): Configuration {
        return config
    }

    override fun createRequest(requestMessage: StreamRequestMessage): Call {
        val method = requestMessage.operation.httpMethodName
        val builder = Request.Builder()
            .url(requestMessage.operation.getURI().toString())
            .method(method, buildRequestBody(requestMessage, method))
        val headers: Map<String, List<String>> = requestMessage.headers
        for (entry in headers.entries) {
            val key = entry.key ?: continue
            val values = entry.value ?: continue
            for (value in values) {
                if (value != null) builder.addHeader(key, value)
            }
        }
        if (requestMessage.headers["user-agent"] == null) {
            builder.header(
                "User-Agent",
                config.getUserAgentValue(requestMessage.udaMajorVersion, requestMessage.udaMinorVersion)
            )
        }
        return httpClient.newCall(builder.build())
    }

    private fun buildRequestBody(requestMessage: StreamRequestMessage, method: String): RequestBody? {
        if (requestMessage.hasBody()) {
            val bytes = requestMessage.bodyBytes
            if (bytes != null && bytes.isNotEmpty()) {
                val contentTypes = requestMessage.headers["content-type"]
                val mediaType = if (contentTypes != null && contentTypes.isNotEmpty()) {
                    MediaType.parse(contentTypes[0])
                } else {
                    null
                }
                return RequestBody.create(mediaType, bytes)
            }
        }
        return if (requiresBody(method)) RequestBody.create(null, ByteArray(0)) else null
    }

    private fun requiresBody(method: String): Boolean {
        return "POST" == method || "NOTIFY" == method || "PUT" == method
    }

    override fun createCallable(
        requestMessage: StreamRequestMessage,
        call: Call
    ): Callable<StreamResponseMessage> {
        return Callable {
            val response = call.execute()
            try {
                val responseMessage = StreamResponseMessage(
                    UpnpResponse(response.code(), response.message())
                )
                val upnpHeaders = UpnpHeaders()
                for (name in response.headers().names()) {
                    for (value in response.headers(name)) {
                        upnpHeaders.add(name, value)
                    }
                }
                responseMessage.setHeaders(upnpHeaders)
                val responseBody = response.body()
                val bytes = if (responseBody == null) ByteArray(0) else responseBody.bytes()
                if (bytes.isNotEmpty()) responseMessage.setBodyCharacters(bytes)
                responseMessage
            } finally {
                response.close()
            }
        }
    }

    override fun abort(call: Call) {
        call.cancel()
    }

    override fun logExecutionException(t: Throwable?): Boolean {
        return false
    }

    override fun stop() {
        httpClient.dispatcher().executorService().shutdown()
        httpClient.connectionPool().evictAll()
    }

    open class Configuration(executorService: ExecutorService) :
        AbstractStreamClientConfiguration(executorService)
}
