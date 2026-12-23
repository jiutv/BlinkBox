package com.github.catvod.crawler.js

import android.content.Context
import android.text.TextUtils
import android.util.Base64
import com.github.catvod.crawler.Spider
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.MD5

import com.whl.quickjs.wrapper.ContextSetter
import com.whl.quickjs.wrapper.Function
import com.whl.quickjs.wrapper.JSArray

import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.JSMethod
import com.whl.quickjs.wrapper.JSObject
import com.whl.quickjs.wrapper.JSUtils
import com.whl.quickjs.wrapper.QuickJSContext
import com.whl.quickjs.wrapper.UriUtil

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

import java.io.ByteArrayInputStream
import java.lang.reflect.Method
import java.util.HashMap
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern

open class JsSpider @Throws(Exception::class) constructor(
    key: String,
    private val api: String,
    private val dex: Class<*>?
) : Spider() {

    private val key: String = "J" + MD5.encode(key)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var ctx: QuickJSContext? = null
    private var jsObject: JSObject? = null
    private var cat: Boolean = false
    private var emptyModuleBytecode: ByteArray? = null
    private val destroyed = AtomicBoolean(false)

    init {
        initializeJS()
    }

    override fun cancelByTag() {
        Connect.cancelByTag("js_okhttp_tag")
    }

    private fun createObject(): JSObject {
        return ctx!!.createNewJSObject()
    }

    private fun createArray(): JSArray {
        return ctx!!.createNewJSArray()
    }

    private fun set(obj: JSObject, name: String, value: Any?) {
        ctx!!.setProperty(obj, name, value)
    }

    private fun get(obj: JSObject, name: String): Any? {
        return ctx!!.getProperty(obj, name)
    }

    private fun toJsonArray(array: JSArray): JSONArray {
        return JSUtils.toJsonArray(array)
    }

    private fun bind(target: JSObject, receiver: Any) {
        for (method in receiver.javaClass.methods) {
            if (method.isAnnotationPresent(ContextSetter::class.java)) {
                try {
                    method.invoke(receiver, ctx)
                } catch (ignored: Throwable) {
                }
            }
        }
        for (method in receiver.javaClass.methods) {
            if (!isQuickJsMethod(method)) continue
            val name = methodName(method)
            set(target, name, object : JSCallFunction {
                override fun call(args: Array<out Any?>?): Any? {
                    return try {
                        method.invoke(receiver, *(args ?: emptyArray<Any?>()))
                    } catch (ignored: Throwable) {
                        null
                    }
                }
            })
        }
    }

    private fun isQuickJsMethod(method: Method): Boolean {
        return method.isAnnotationPresent(Function::class.java) || method.isAnnotationPresent(JSMethod::class.java)
    }

    private fun methodName(method: Method): String {
        val function = method.getAnnotation(Function::class.java)
        if (function != null && !TextUtils.isEmpty(function.name)) return function.name
        return method.name
    }

    private fun submit(runnable: Runnable) {
        if (!destroyed.get()) executor.submit(runnable)
    }

    private fun <T> submit(callable: Callable<T>): Future<T> {
        return executor.submit(callable)
    }

    private fun call(func: String, vararg args: Any?): Any? {
//        return executor.submit((FunCall.call(jsObject, func, args))).get();
        if (destroyed.get() || jsObject == null) return null
        val obj = jsObject ?: return null
        return try {
            submit(Callable<Any?> { Async.run(obj, func, args).get() }).get() // 等待 executor 线程完成 JS 调用
        } catch (e: InterruptedException) {
            LOG.i("Executor 提交或等待失败" + e)
            null
        } catch (e: ExecutionException) {
            LOG.i("Executor 提交或等待失败" + e)
            null
        }
    }

    private fun cfg(ext: String?): JSObject {
        val cfg = createObject()
        set(cfg, "stype", 3)
        set(cfg, "skey", if (TextUtils.isEmpty(siteKey)) key else siteKey)
        if (Json.invalid(ext)) set(cfg, "ext", ext)
        else set(cfg, "ext", ctx!!.parse(ext) as JSObject)
        return cfg
    }

    override fun init(context: Context?, extend: String?) {
        try {
            if (cat) call("init", submit(Callable { cfg(extend) }).get())
            else call("init", if (Json.valid(extend)) ctx!!.parse(extend) else extend)
        } catch (e: Exception) {
        }
    }

    override fun homeContent(filter: Boolean): String? {
        return try {
            call("home", filter) as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun homeVideoContent(): String? {
        return try {
            call("homeVod") as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun categoryContent(tid: String?, pg: String?, filter: Boolean, extend: HashMap<String, String>?): String? {
        return try {
            val obj = submit(Callable { JSUtils<String>().toObj(ctx, extend) }).get()
            call("category", tid, pg, filter, obj) as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun detailContent(ids: List<String>?): String? {
        return try {
            call("detail", ids!![0]) as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun searchContent(key: String?, quick: Boolean): String? {
        return try {
            call("search", key, quick) as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun playerContent(flag: String?, id: String?, vipFlags: List<String>?): String? {
        return try {
            val array = submit(Callable { JSUtils<String>().toArray(ctx, vipFlags) }).get()
            call("play", flag, id, array) as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun liveContent(url: String?): String? {
        return try {
            call("live", url) as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun manualVideoCheck(): Boolean {
        return try {
            call("sniffer") as Boolean
        } catch (e: Exception) {
            false
        }
    }

    override fun isVideoFormat(url: String?): Boolean {
        return try {
            call("isVideo", url) as Boolean
        } catch (e: Exception) {
            false
        }
    }

    override fun proxyLocal(params: Map<String, String>?): Array<Any?>? {
        return try {
            val p = params ?: throw NullPointerException()
            if ("catvod" == p["from"]) proxy2(p)
            else submit(Callable { proxy1(p) }).get()
        } catch (e: Exception) {
            arrayOfNulls<Any>(0)
        }
    }

    override fun action(action: String?): String? {
        return try {
            call("action", action) as String?
        } catch (e: Exception) {
            null
        }
    }

    override fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        try {
            executor.submit(Runnable {
                try {
                    jsObject = null
                    ctx?.destroy()
                } catch (th: Throwable) {
                    LOG.i("echo-js-destroy-error " + th.message)
                } finally {
                    executor.shutdown()
                }
            })
        } catch (th: Throwable) {
            executor.shutdownNow()
        }
    }

    private fun initializeJS() {
        submit(Callable<Any?> {
            if (ctx == null) createCtx()
            if (dex != null) createDex()

            val content = FileUtils.loadModule(api)
            if (isInvalidModuleContent(content)) return@Callable null
            val text = content!!

            if (text.startsWith("//bb")) {
                cat = true
                val b = Base64.decode(text.replace("//bb", ""), 0)
                try {
                    ctx!!.execute(byteFF(b))
                    ctx!!.evaluateModule(String.format(SPIDER_STRING_CODE, key + ".js") + "globalThis." + key + " = globalThis.__JS_SPIDER__;", "tv_box_root.js")
                } catch (th: Throwable) {
                    LOG.i("echo-bytecode-execute-error " + api + ", msg=" + th.message)
                    return@Callable null
                }
                //ctx.execute(byteFF(b), key + ".js","__jsEvalReturn");
                //ctx.evaluate("globalThis." + key + " = __JS_SPIDER__;");
            } else {
                var moduleContent = text
                if (moduleContent.contains("__JS_SPIDER__")) {
                    moduleContent = moduleContent.replace(Regex("__JS_SPIDER__\\s*="), "export default ")
                }
                var moduleExtName = "default"
                if (moduleContent.contains("__jsEvalReturn") && !moduleContent.contains("export default")) {
                    moduleExtName = "__jsEvalReturn"
                    cat = true
                }
                try {
                    ctx!!.evaluateModule(moduleContent, api)
                    ctx!!.evaluateModule(String.format(SPIDER_STRING_CODE, api) + "globalThis." + key + " = globalThis.__JS_SPIDER__;", "tv_box_root.js")
                } catch (th: Throwable) {
                    LOG.i("echo-evaluateModule-error " + api + ", msg=" + th.message)
                    return@Callable null
                }
                //ctx.evaluateModule(content, api, moduleExtName);
                //ctx.evaluate("globalThis." + key + " = __JS_SPIDER__;");
            }
            jsObject = get(ctx!!.getGlobalObject(), key) as JSObject?
            if (jsObject != null) jsObject!!.hold()
            null
        }).get()
    }

    private fun createCtx() {
        ctx = QuickJSContext.create()
        emptyModuleBytecode = ctx!!.compileModule(EMPTY_MODULE_CODE, "empty.js")
        ctx!!.setModuleLoader(object : QuickJSContext.BytecodeModuleLoader() {
            override fun getModuleBytecode(moduleName: String?): ByteArray? {
                val ss = FileUtils.loadModule(moduleName)
                if (isInvalidModuleContent(ss)) {
                    return compileEmptyModule(moduleName)
                }
                val text = ss!!
                if (text.startsWith("//DRPY")) {
                    try {
                        val bytes = bytecode(Base64.decode(text.replace("//DRPY", ""), Base64.URL_SAFE))
                        return bytes ?: compileEmptyModule(moduleName)
                    } catch (th: Throwable) {
                        LOG.i("echo-bytecode-module-error " + moduleName + ", msg=" + th.message)
                        return compileEmptyModule(moduleName)
                    }
                } else if (text.startsWith("//bb")) {
                    try {
                        val b = Base64.decode(text.replace("//bb", ""), 0)
                        return byteFF(b)
                    } catch (th: Throwable) {
                        LOG.i("echo-bytecode-module-error " + moduleName + ", msg=" + th.message)
                        return compileEmptyModule(moduleName)
                    }
                } else {
                    return compileModule(moduleName, text)
                }
            }

            override fun moduleNormalizeName(moduleBaseName: String?, moduleName: String?): String? {
                return UriUtil.resolve(moduleBaseName, moduleName)
            }
        })
        ctx!!.setConsole(object : QuickJSContext.Console {
            override fun log(s: String?) {
                LOG.i("echo-QuJs " + s)
            }

            override fun info(s: String?) {
                LOG.i("echo-QuJs " + s)
            }

            override fun warn(s: String?) {
                LOG.i("echo-QuJs " + s)
            }

            override fun error(s: String?) {
                LOG.i("echo-QuJs " + s)
            }
        })

        bind(ctx!!.getGlobalObject(), Global(executor))

        val localObj = createObject()
        set(ctx!!.getGlobalObject(), "local", localObj)
        bind(localObj, local())

        val net = FileUtils.loadModule("net.js")
        if (!isInvalidModuleContent(net)) ctx!!.getGlobalObject().getContext().evaluate(net)
        preloadTemplate()
    }

    private fun compileEmptyModule(moduleName: String?): ByteArray? {
        LOG.i("echo-getModuleBytecode empty :" + moduleName)
        return emptyModuleBytecode
    }

    private fun bytecode(bytes: ByteArray?): ByteArray? {
        if (bytes == null || bytes.isEmpty()) return null
        if (bytes[0] == BYTECODE_VERSION) return bytes
        LOG.i("echo-bytecode-version-mismatch actual=" + bytes[0] + ", expected=" + BYTECODE_VERSION)
        return null
    }

    private fun compileModule(moduleName: String?, content: String): ByteArray? {
        return try {
            if (moduleName != null && moduleName.contains("cheerio.min.js")) {
                val bytes = ctx!!.compileModule(content, "cheerio.min.js")
                FileUtils.setCacheByte("cheerio.min", bytes)
                bytes
            } else if (moduleName != null && moduleName.contains("crypto-js.js")) {
                val bytes = ctx!!.compileModule(content, "crypto-js.js")
                FileUtils.setCacheByte("crypto-js", bytes)
                bytes
            } else {
                ctx!!.compileModule(content, moduleName)
            }
        } catch (th: Throwable) {
            LOG.i("echo-compileModule-error " + moduleName + ", msg=" + th.message)
            compileEmptyModule(moduleName)
        }
    }

    private fun isInvalidModuleContent(content: String?): Boolean {
        if (TextUtils.isEmpty(content)) return true
        var trim = content!!.trim()
        if (trim.startsWith("\uFEFF")) trim = trim.substring(1).trim()
        val lower = trim.lowercase()
        return lower.startsWith("<")
                || lower.startsWith("{\"code\":404")
                || lower.startsWith("404")
                || lower.startsWith("not found")
    }

    private fun preloadTemplate() {
        try {
            val template = "import tpl from '模板.js';\n" + "globalThis.muban = tpl.muban;\n" + "globalThis.getMubans = tpl.getMubans;"
            ctx!!.evaluateModule(template, "tv_box_template.js")
        } catch (th: Throwable) {
            LOG.i("echo-preloadTemplate-error " + th.message)
        }
    }

    private fun createDex() {
        try {
            val obj = createObject()
            val clz = dex!!
            val classes = clz.declaredClasses
            set(ctx!!.getGlobalObject(), "jsapi", obj)
            if (classes.isEmpty()) invokeSingle(clz, obj)
            if (classes.isNotEmpty()) invokeMultiple(clz, obj)
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }

    private fun invokeSingle(clz: Class<*>, jsObj: JSObject) {
        invoke(clz, jsObj, clz.getDeclaredConstructor(QuickJSContext::class.java).newInstance(ctx))
    }

    private fun invokeMultiple(clz: Class<*>, jsObj: JSObject) {
        for (subClz in clz.declaredClasses) {
            val javaObj = subClz.getDeclaredConstructor(clz).newInstance(clz.getDeclaredConstructor(QuickJSContext::class.java).newInstance(ctx))
            val subObj = createObject()
            invoke(subClz, subObj, javaObj)
            set(jsObj, subClz.simpleName, subObj)
        }
    }

    private fun invoke(clz: Class<*>, jsObj: JSObject, javaObj: Any) {
        for (method in clz.methods) {
            if (!isQuickJsMethod(method)) continue
            invoke(jsObj, method, javaObj)
        }
    }

    private fun invoke(jsObj: JSObject, method: Method, javaObj: Any) {
        set(jsObj, methodName(method), object : JSCallFunction {
            override fun call(args: Array<out Any?>?): Any? {
                return try {
                    method.invoke(javaObj, *(args ?: emptyArray<Any?>()))
                } catch (e: Throwable) {
                    null
                }
            }
        })
    }

    private fun getContent(): String? {
        val global = "globalThis." + key
        val content = FileUtils.loadModule(api)
        if (isInvalidModuleContent(content)) return null
        val text = content!!
        return if (text.contains("__jsEvalReturn")) {
            ctx!!.evaluate("req = http")
            text + global + " = __jsEvalReturn()"
        } else if (text.contains("__JS_SPIDER__")) {
            text.replace("__JS_SPIDER__", global)
        } else {
            text.replace(Regex("export default.*?[{]"), global + " = {")
        }
    }

    private fun proxy1(params: Map<String, String>): Array<Any?> {
        val obj = JSUtils<String>().toObj(ctx, params)
        val array = toJsonArray(jsObject!!.getJSFunction("proxy").call(obj) as JSArray)
        val headerAvailable = array.length() > 3 && array.opt(3) != null
        val result = arrayOfNulls<Any>(4)
        result[0] = array.opt(0)
        result[1] = array.opt(1)
        result[2] = getStream(array.opt(2))
        result[3] = if (headerAvailable) getHeader(array.opt(3)) else null
        if (array.length() > 4) {
            try {
                if (array.optInt(4) == 1) {
                    var content = array.optString(2)
                    if (content.contains("base64,")) content = content.substring(content.indexOf("base64,") + 7)
                    result[2] = ByteArrayInputStream(Base64.decode(content, Base64.DEFAULT))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return result
    }

    private fun getHeader(headerRaw: Any?): Map<String, String> {
        val headers = HashMap<String, String>()
        if (headerRaw is JSONObject) {
            val json = headerRaw
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                headers[key] = json.optString(key)
            }
        } else if (headerRaw is String) {
            try {
                val json = JSONObject(headerRaw)
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    headers[key] = json.optString(key)
                }
            } catch (e: JSONException) {
                LOG.i("getHeader: 无法解析 String 为 JSON" + e)
            }
        } else if (headerRaw is Map<*, *>) {
            //noinspection unchecked
            for ((key, value) in headerRaw) {
                headers[key.toString()] = value.toString()
            }
        }
        return headers
    }

    private fun proxy2(params: Map<String, String>): Array<Any?> {
        val url = params["url"]
        val header = params["header"]
        val array = submit(Callable { JSUtils<String>().toArray(ctx, Pattern.compile("/").split(url!!).toList()) }).get()
        val obj = submit(Callable { ctx!!.parse(header) }).get()
        val json = call("proxy", array, obj) as String?
        val res = Res.objectFrom(json)!!
        var contentType = res.getContentType()
        if (TextUtils.isEmpty(contentType)) contentType = "application/octet-stream"
        val result = arrayOfNulls<Any>(3)
        result[0] = 200
        result[1] = contentType
        if (res.getBuffer() == 2) {
            result[2] = ByteArrayInputStream(Base64.decode(res.getContent(), Base64.DEFAULT))
        } else {
            result[2] = ByteArrayInputStream(res.getContent().toByteArray())
        }
        return result
    }

    private fun getStream(o: Any?): ByteArrayInputStream {
        return if (o is JSONArray) {
            val a = o
            val bytes = ByteArray(a.length())
            for (i in 0 until a.length()) bytes[i] = a.optInt(i).toByte()
            ByteArrayInputStream(bytes)
        } else {
            ByteArrayInputStream(o!!.toString().toByteArray())
        }
    }

    companion object {
        private const val BYTECODE_VERSION: Byte = 67
        private const val EMPTY_MODULE_CODE = "const empty = null;\n" +
                "export default empty;\n" +
                "export const JSEncrypt = empty;\n" +
                "export const NodeRSA = empty;\n" +
                "export const pako = empty;\n" +
                "export const JSON5 = empty;\n" +
                "export const mb = empty;\n" +
                "export const parse = empty;\n" +
                "export const stringify = empty;\n" +
                "export const inflate = empty;\n" +
                "export const deflate = empty;\n" +
                "export const gzip = empty;\n" +
                "export const ungzip = empty;\n" +
                "export const encrypt = empty;\n" +
                "export const decrypt = empty;"

        private const val SPIDER_STRING_CODE = "import * as spider from '%s'\n\n" +
                "if (!globalThis.__JS_SPIDER__) {\n" +
                "    if (spider.__jsEvalReturn) {\n" +
                "        globalThis.req = http\n" +
                "        globalThis.__JS_SPIDER__ = spider.__jsEvalReturn()\n" +
                "        globalThis.__JS_SPIDER__.is_cat = true\n" +
                "    } else if (spider.default) {\n" +
                "        globalThis.__JS_SPIDER__ = typeof spider.default === 'function' ? spider.default() : spider.default\n" +
                "    }\n" +
                "}\n";

        @JvmStatic
        fun byteFF(bytes: ByteArray): ByteArray {
            val newBt = ByteArray(bytes.size - 4)
            newBt[0] = BYTECODE_VERSION
            System.arraycopy(bytes, 5, newBt, 1, bytes.size - 5)
            return newBt
        }
    }
}
