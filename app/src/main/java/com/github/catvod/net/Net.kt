package com.github.catvod.net

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer
import java.util.function.Supplier

/**
 * FongMi catvod `com.github.catvod.net.Net` 的兼容实现。
 *
 * 覆盖请求、JSON/文本、Cookie/session、缓存、批量、下载、WebSocket，
 * 方法签名与 FongMi 对齐，方便直接运行基于新版 catvod 编译的 JAR。
 */
class Net @JvmOverloads constructor(
    private val cookies: Cookies? = null,
) : AutoCloseable {

    constructor(cookies: Cookies?, siteKey: String?) : this(cookies)

    interface Cookies {
        fun getCookie(url: String): String
        fun setCookie(url: String, cookie: String): Boolean
    }

    fun interface Mapper<T, R> {
        @Throws(Exception::class)
        fun apply(item: T, index: Int): R
    }

    private data class CacheEntry(val value: String, val expiresAt: Long)

    private val localCookies = ConcurrentHashMap<String, String>()
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "catvod-net").apply { isDaemon = true }
    }

    @Volatile
    private var closed = false

    fun session(): Net = Net()

    fun getCookie(url: String): String {
        checkOpen()
        val resolved = cookies?.getCookie(url)
        if (resolved != null) return resolved
        return localCookies[host(url)].orEmpty()
    }

    fun setCookie(url: String, value: String): Boolean {
        checkOpen()
        if (cookies != null) return cookies.setCookie(url, value)
        val key = host(url)
        if (key.isBlank()) return false
        if (value.isBlank()) localCookies.remove(key) else localCookies[key] = value
        return true
    }

    fun sleep(milliseconds: Long) {
        if (milliseconds > 0) Thread.sleep(milliseconds)
    }

    // ---- cache ----

    fun cached(key: String, options: String?, loader: Callable<String>): String {
        checkOpen()
        val ttl = ttl(options)
        val now = System.currentTimeMillis()
        val entry = cache[key]
        if (entry != null && now < entry.expiresAt) return entry.value
        return try {
            val value = loader.call()
            cache[key] = CacheEntry(value, now + ttl)
            value
        } catch (error: Exception) {
            // stale：刷新失败时继续用旧值
            if (entry != null) entry.value else throw error
        }
    }

    fun cachedAsync(
        key: String,
        options: String?,
        loader: Supplier<CompletableFuture<String>>,
    ): CompletableFuture<String> {
        checkOpen()
        val entry = cache[key]
        if (entry != null && System.currentTimeMillis() < entry.expiresAt) {
            return CompletableFuture.completedFuture(entry.value)
        }
        val ttl = ttl(options)
        return CompletableFuture.supplyAsync({ loader.get() }, executor)
            .thenCompose<String> { it }
            .whenComplete { value, _ ->
                if (value != null) cache[key] = CacheEntry(value, System.currentTimeMillis() + ttl)
            }
    }

    fun peek(key: String): String {
        checkOpen()
        return cache[key]?.value.orEmpty()
    }

    fun refresh(key: String, options: String?, loader: Callable<String>) {
        checkOpen()
        val ttl = ttl(options)
        executor.execute {
            runCatching {
                cache[key] = CacheEntry(loader.call(), System.currentTimeMillis() + ttl)
            }
        }
    }

    fun clearCache(key: String) {
        cache.remove(key)
    }

    fun invalidateCache(key: String, expected: String): Boolean {
        val entry = cache[key] ?: return false
        if (entry.value != expected) return false
        cache.remove(key)
        return true
    }

    fun clearCache() {
        cache.clear()
    }

    // ---- text / json ----

    fun json(url: String, options: String?): String {
        val text = jsonText(url, options)
        runCatching { JsonParser.parseString(text) }
            .getOrElse { throw IllegalStateException("Invalid JSON", it) }
        return text
    }

    fun jsonText(url: String, options: String?): String {
        val opts = NetOptions.from(options)
        if (opts.getBuffer() != 0) throw IllegalArgumentException("JSON requests require text content")
        val result = request(url, opts)
        result.error?.let { throw IllegalStateException(it) }
        val code = result.code as? Int ?: 0
        if (code < 200 || code >= 300) throw IllegalStateException("HTTP $code")
        return result.text(opts)
    }

    fun req(url: String, json: String?): String {
        val options = NetOptions.from(json)
        return try {
            request(url, options).json(options)
        } catch (error: Throwable) {
            Result.failure(error).json(options)
        }
    }

    fun get(url: String): String = get(url, null as Map<String, String>?)

    fun get(url: String, headers: Map<String, String>?): String =
        text(url, NetOptions.text("GET", null, headers, TEXT_TIMEOUT))

    fun get(url: String, timeout: Int): String =
        text(url, NetOptions.text("GET", null, null, timeout))

    fun post(url: String, json: String?): String = post(url, json, null)

    fun post(url: String, json: String?, headers: Map<String, String>?): String =
        text(url, NetOptions.text("POST", json, headers, TEXT_TIMEOUT))

    fun ws(url: String, json: String?): String {
        val options = NetOptions.from(json)
        return try {
            socket(url, options).json(options)
        } catch (error: Throwable) {
            Result.failure(error).json(options)
        }
    }

    fun reqParts(url: String, json: String?): Array<Any?> = parts(url, json, false)

    fun wsParts(url: String, json: String?): Array<Any?> = parts(url, json, true)

    // ---- request ----

    fun request(url: String, options: NetOptions): Result {
        if (closed) return Result.failure(IllegalStateException("Network owner closed"))
        return try {
            val request = buildRequest(url, options)
            val timeout = when {
                options.getCallTimeout() > 0 -> options.getCallTimeout()
                else -> options.getTimeout()
            }
            OkHttp.client(timeout.toLong()).newCall(request).execute().use { response ->
                if (options.isCookie()) storeCookies(request.url.toString(), response)
                Result.success(
                    response.code,
                    headerMap(response),
                    response.body?.bytes() ?: ByteArray(0),
                    true,
                )
            }
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private fun buildRequest(url: String, options: NetOptions): Request {
        val target = appendParams(url, options.getParams())
        val builder = Request.Builder().url(target)
        options.getHeader().forEach { (key, value) ->
            runCatching { builder.header(key, value) }
        }
        if (options.isCookie()) {
            val saved = cookies?.getCookie(target) ?: localCookies[host(target)]
            if (!saved.isNullOrEmpty()) builder.header("Cookie", saved)
        }
        val body = options.message()
        if (options.getMethod().equals("post", ignoreCase = true)) {
            builder.post((body ?: "").toRequestBody(null))
        } else {
            builder.get()
        }
        return builder.build()
    }

    fun requestAsync(url: String, options: NetOptions): CompletableFuture<Result> =
        CompletableFuture.supplyAsync({ request(url, options) }, executor)

    fun enqueue(url: String, options: NetOptions, complete: Consumer<Result>) {
        requestAsync(url, options).whenComplete { result, error ->
            complete.accept(
                result ?: Result.failure(error ?: IllegalStateException("Request failed")),
            )
        }
    }

    fun webSocket(url: String, options: NetOptions, complete: Consumer<Result>) {
        socketAsync(url, options).whenComplete { result, error ->
            complete.accept(
                result ?: Result.failure(error ?: IllegalStateException("WebSocket failed")),
            )
        }
    }

    fun socketAsync(url: String, options: NetOptions): CompletableFuture<Result> =
        CompletableFuture.supplyAsync({ socket(url, options) }, executor)

    fun connect(url: String, json: String?, listener: NetSocket.Listener?): NetSocket {
        if (listener == null) throw IllegalArgumentException("WebSocket requires a listener")
        val options = NetOptions.from(json)
        if (options.getTimeout() <= 0) {
            throw IllegalArgumentException("WebSocket requires a connect deadline")
        }
        val builder = Request.Builder().url(url)
        options.getHeader().forEach { (key, value) ->
            runCatching { builder.header(key, value) }
        }
        val client = OkHttp.client().newBuilder()
            .pingInterval(options.getPing().toLong(), TimeUnit.MILLISECONDS)
            .build()
        val socket = NetSocket(url, options, listener) { response -> storeCookies(url, response) }
        socket.start(client, builder.build())
        return socket
    }

    fun requestStreamAsync(
        url: String,
        options: NetOptions,
    ): CompletableFuture<StreamResult> = CompletableFuture.supplyAsync({
        if (closed) throw IllegalStateException("Network owner closed")
        val timeout = when {
            options.getCallTimeout() > 0 -> options.getCallTimeout()
            else -> options.getTimeout()
        }
        val call = OkHttp.client(timeout.toLong()).newCall(buildRequest(url, options))
        val response = call.execute()
        if (!response.isSuccessful) {
            val code = response.code
            response.close()
            throw IOException("HTTP $code")
        }
        StreamResult(call, response)
    }, executor)

    // ---- batch ----

    @Throws(IOException::class)
    fun batch(requests: String): Array<Result> = batch(requests, 4)

    @Throws(IOException::class)
    fun batch(requests: String, limit: Int): Array<Result> {
        if (limit < 1) throw IllegalArgumentException("Batch limit must be positive")
        val array = JsonParser.parseString(requests).asJsonArray
        if (array.size() == 0) {
            checkOpen()
            return emptyArray()
        }
        val pool = Executors.newFixedThreadPool(limit.coerceAtMost(8))
        return try {
            val futures = array.map { element ->
                pool.submit(Callable {
                    val item = element.asJsonObject
                    val url = item.get("url").asString
                    val options = item.get("options")?.takeIf { it.isJsonObject }?.toString()
                    request(url, NetOptions.from(options))
                })
            }
            futures.map { it.get() }.toTypedArray()
        } catch (error: ExecutionException) {
            throw IOException(error.cause)
        } finally {
            pool.shutdown()
        }
    }

    @Throws(IOException::class)
    fun batchParts(requests: String, limit: Int): Array<Array<Any?>> {
        val items = JsonParser.parseString(requests).asJsonArray
        val results = batch(requests, limit)
        return Array(results.size) { index ->
            val options = items[index].asJsonObject.get("options")
                ?.takeIf { it.isJsonObject }?.toString()
            results[index].parts(NetOptions.from(options))
        }
    }

    // ---- download ----

    @Throws(IOException::class)
    fun download(url: String, json: String?, file: File) {
        try {
            downloadAsync(url, json, file).get()
        } catch (error: ExecutionException) {
            throw (error.cause as? IOException) ?: IOException(error.cause)
        }
    }

    fun downloadAsync(url: String, json: String?, file: File): CompletableFuture<String> =
        CompletableFuture.supplyAsync({
            val options = NetOptions.from(json)
            val target = if (file.isAbsolute) {
                file
            } else {
                File(System.getProperty("java.io.tmpdir") ?: ".", file.path)
            }
            target.parentFile?.mkdirs()
            val builder = Request.Builder().url(url)
            options.getHeader().forEach { (key, value) -> builder.header(key, value) }
            val call = OkHttp.client(60_000L).newCall(builder.build())
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty body")
                val max = options.getMaxBytes()
                if (body.contentLength() > max) throw IOException("Download exceeds size limit")
                body.byteStream().use { input ->
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > max) throw IOException("Download exceeds size limit")
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
            target.absolutePath
        }, executor)

    // ---- parallel map ----

    @Throws(Exception::class)
    fun <T, R> map(items: List<T>?, mapper: Mapper<T, R>?, limit: Int): List<R> {
        if (items == null || mapper == null || limit < 1) {
            throw IllegalArgumentException("Invalid map options")
        }
        if (items.isEmpty()) {
            checkOpen()
            return emptyList()
        }
        val pool = Executors.newFixedThreadPool(limit.coerceAtMost(8))
        return try {
            val futures = items.mapIndexed { index, item ->
                pool.submit(Callable { mapper.apply(item, index) })
            }
            futures.map { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    @Throws(Exception::class)
    fun <T, R> map(items: List<T>, mapper: Mapper<T, R>): List<R> = map(items, mapper, 4)

    override fun close() {
        closed = true
        localCookies.clear()
        cache.clear()
    }

    // ---- internals ----

    private fun checkOpen() {
        if (closed) throw IllegalStateException("Network owner closed")
    }

    private fun <T> failedFuture(error: Throwable): CompletableFuture<T> =
        CompletableFuture<T>().apply { completeExceptionally(error) }

    private fun text(url: String, options: NetOptions): String {
        val result = request(url, options)
        result.error?.let { throw IllegalStateException(it) }
        return result.text(options)
    }

    private fun parts(url: String, json: String?, webSocket: Boolean): Array<Any?> {
        val options = NetOptions.from(json)
        return try {
            val result = if (webSocket) socket(url, options) else request(url, options)
            result.parts(options)
        } catch (error: Throwable) {
            Result.failure(error).parts(options)
        }
    }

    private fun socket(url: String, options: NetOptions): Result {
        val latch = CountDownLatch(1)
        val result = AtomicReference<Result>()
        val builder = Request.Builder().url(url)
        options.getHeader().forEach { (key, value) ->
            runCatching { builder.header(key, value) }
        }
        val socket = OkHttp.client().newWebSocket(
            builder.build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val message = options.message()
                    if (!message.isNullOrEmpty()) webSocket.send(message)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    result.compareAndSet(
                        null,
                        Result.success(200, emptyMap(), text.toByteArray(Charsets.UTF_8), false),
                    )
                    latch.countDown()
                    runCatching { webSocket.close(1000, null) }
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    result.compareAndSet(
                        null,
                        Result.success(200, emptyMap(), bytes.toByteArray(), false),
                    )
                    latch.countDown()
                    runCatching { webSocket.close(1000, null) }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    result.compareAndSet(null, Result.failure(t))
                    latch.countDown()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    latch.countDown()
                }
            },
        )
        latch.await(options.getTimeout().toLong(), TimeUnit.MILLISECONDS)
        runCatching { socket.cancel() }
        return result.get() ?: Result.failure(IllegalStateException("WebSocket timeout"))
    }

    private fun appendParams(url: String, params: JsonElement?): String {
        if (params == null || !params.isJsonObject) return url
        val base = url.toHttpUrlOrNull() ?: return url
        val builder = base.newBuilder()
        for ((key, value) in params.asJsonObject.entrySet()) {
            builder.addQueryParameter(key, textValue(value))
        }
        return builder.build().toString()
    }

    private fun headerMap(response: Response): Map<String, Any> {
        val values = LinkedHashMap<String, Any>()
        for ((key, list) in response.headers.toMultimap()) {
            values[key] = if (list.size == 1) list[0] else list
        }
        return values
    }

    private fun storeCookies(url: String, response: Response) {
        val saved = response.headers("Set-Cookie")
        if (saved.isEmpty()) return
        val value = saved.joinToString("; ") { it.substringBefore(';') }
        if (cookies != null) {
            cookies.setCookie(url, value)
        } else {
            val key = host(url)
            if (key.isNotBlank()) localCookies[key] = value
        }
    }

    private fun ttl(options: String?): Long {
        if (options.isNullOrBlank()) return DEFAULT_TTL
        return runCatching {
            JsonParser.parseString(options).asJsonObject.get("ttl")?.asLong ?: DEFAULT_TTL
        }.getOrDefault(DEFAULT_TTL)
    }

    private fun textValue(element: JsonElement): String =
        if (element.isJsonPrimitive) element.asString else element.toString()

    private fun host(url: String): String =
        runCatching { url.toHttpUrlOrNull()?.host }.getOrNull().orEmpty()

    inner class StreamResult internal constructor(
        private val call: okhttp3.Call,
        private val response: Response,
    ) : InputStream() {

        @JvmField
        val code: Int = response.code

        @JvmField
        val headers: Map<String, Any> = headerMap(response)

        @JvmField
        val contentType: String = response.header("Content-Type") ?: "application/octet-stream"

        private val input: InputStream =
            response.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))

        private val finished = java.util.concurrent.atomic.AtomicBoolean(false)

        override fun read(): Int = input.read()

        override fun read(b: ByteArray, off: Int, len: Int): Int = input.read(b, off, len)

        fun readAsync(bytes: ByteBuffer): CompletableFuture<Int> {
            if (bytes.isReadOnly || !bytes.hasRemaining() || bytes.remaining() > 1024 * 1024) {
                return failedFuture(
                    IllegalArgumentException("Read requires a writable range of 1..1048576 bytes"),
                )
            }
            return CompletableFuture.supplyAsync({
                val buffer = ByteArray(bytes.remaining())
                val read = input.read(buffer)
                if (read > 0) bytes.put(buffer, 0, read)
                read
            }, executor)
        }

        override fun close() {
            if (!finished.compareAndSet(false, true)) return
            runCatching { response.close() }
            runCatching { call.cancel() }
        }
    }

    class Result internal constructor(
        @JvmField val code: Any,
        @JvmField val headers: Map<String, Any>,
        @JvmField val body: ByteArray,
        @JvmField val error: String?,
        private val http: Boolean,
    ) {

        fun text(): String = text(NetOptions())

        fun text(options: NetOptions): String {
            val charset = runCatching { Charset.forName(options.getCharset()) }
                .getOrDefault(Charsets.UTF_8)
            return String(body, charset)
        }

        fun json(options: NetOptions): String {
            val result = LinkedHashMap<String, Any?>()
            result["code"] = code
            result["headers"] = headers
            if (error != null) result["error"] = error
            result["content"] = content(options)
            return Gson().toJson(result)
        }

        fun parts(options: NetOptions): Array<Any?> {
            val metadata = LinkedHashMap<String, Any?>()
            metadata["code"] = code
            metadata["headers"] = headers
            if (error != null) metadata["error"] = error
            return arrayOf(Gson().toJson(metadata), content(options))
        }

        private fun content(options: NetOptions): Any {
            if (error != null) return ""
            return when (options.getBuffer()) {
                0 -> text(options)
                2 -> body.toByteString().base64()
                else -> body
            }
        }

        companion object {

            @JvmStatic
            fun failure(error: Throwable): Result =
                failure(error.message ?: error.javaClass.simpleName)

            @JvmStatic
            fun failure(message: String): Result =
                Result("", emptyMap(), ByteArray(0), message, false)

            internal fun success(
                code: Int,
                headers: Map<String, Any>,
                body: ByteArray,
                http: Boolean,
            ): Result = Result(code, headers, body, null, http)
        }
    }

    companion object {
        private const val TEXT_TIMEOUT = 15000
        private const val DEFAULT_TTL = 300_000L
    }
}
