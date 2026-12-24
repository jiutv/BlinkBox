package com.github.tvbox.osc.util

import com.github.tvbox.osc.util.ConfigHealthChecker.RequestTrace
import com.github.tvbox.osc.util.ConfigHealthChecker.SiteCheckResult
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 把站点体检抓到的请求记录导出为：
 * 1. 可读的完整请求日志文本（站点字段 + 每条请求的参数/请求头/响应预览 + cURL）；
 * 2. 可直接编译的 TVBox Java Spider 骨架（csp_ 类）。
 *
 * 目的：抓包参数直接对照写出 Java 爬虫，省去自己在手机上抓包。
 */
object RequestLogExporter {

    // ===== 文本日志 =====

    fun buildLogText(site: SiteCheckResult, apiUrl: String = ""): String {
        val sb = StringBuilder()
        sb.appendLine("========== BlinkBox 站点请求日志 ==========")
        if (apiUrl.isNotEmpty()) sb.appendLine("配置地址: $apiUrl")
        sb.appendLine("站点名称: ${site.name}")
        sb.appendLine("站点 key: ${site.key}")
        sb.appendLine("类型: ${site.type} (${typeLabel(site.type)})")
        sb.appendLine("协议: ${site.protocol}")
        sb.appendLine("接口/api: ${site.api}")
        sb.appendLine("站点地址: ${site.primaryUrl.ifEmpty { "（未抓到，见下方请求 URL）" }}")
        sb.appendLine("检测结果: ${if (site.ok) "可用" else "失败"}")
        if (site.error.isNotEmpty()) sb.appendLine("错误: ${site.error}")
        site.warnings.forEach { sb.appendLine("警告: $it") }
        sb.appendLine(
            "耗时: ${site.latencyMs}ms" +
                (if (site.httpStatus > 0) " · HTTP ${site.httpStatus}" else "") +
                (if (site.bytes > 0) " · ${ConfigHealthChecker.formatBytes(site.bytes)}" else "") +
                " · 请求 ${site.trace.size} 条" +
                (if (site.classCount > 0 || site.itemCount > 0) " · 分类 ${site.classCount}/内容 ${site.itemCount}" else "")
        )
        if (site.sampleClassId.isNotEmpty() || site.sampleVideoId.isNotEmpty()) {
            sb.appendLine("抓取样本: 分类 tid=${site.sampleClassId.ifEmpty { "-" }} · 视频 id=${site.sampleVideoId.ifEmpty { "-" }}")
        }
        sb.appendLine()
        if (site.detailLines.isNotEmpty()) {
            sb.appendLine("---------- 站点配置字段 ----------")
            site.detailLines.forEach { sb.appendLine(it) }
            sb.appendLine()
        }
        sb.appendLine("---------- 请求记录（${site.trace.size} 条） ----------")
        if (site.trace.isEmpty()) {
            sb.appendLine("（无请求记录；Spider 站点请先点「抓取完整请求日志」或「深度体检」）")
        }
        site.trace.forEachIndexed { index, trace ->
            sb.appendLine()
            val title = StringBuilder()
            title.append("[${index + 1}] ${trace.method} · ${trace.label}")
            if (trace.stage.isNotEmpty()) title.append(" · ${trace.stage}")
            title.append(if (trace.ok) " · 成功" else " · 失败")
            if (trace.status > 0) title.append(" · HTTP ${trace.status}")
            title.append(" · ${trace.elapsedMs}ms")
            if (trace.bytes > 0) title.append(" · ${ConfigHealthChecker.formatBytes(trace.bytes)}")
            sb.appendLine(title.toString())
            if (trace.url.isNotEmpty()) sb.appendLine("URL: ${trace.url}")
            if (trace.query.isNotEmpty()) {
                sb.appendLine("Query 参数:")
                trace.query.lines().forEach { sb.appendLine("  $it") }
            }
            if (trace.headers.isNotEmpty()) {
                sb.appendLine("请求头:")
                trace.headers.lines().forEach { sb.appendLine("  $it") }
            }
            if (trace.requestBody.isNotEmpty()) {
                sb.appendLine("请求体:")
                trace.requestBody.lines().forEach { sb.appendLine("  $it") }
            } else if (trace.method.equals("POST", true)) {
                sb.appendLine("请求体: （空）")
            }
            if (trace.contentType.isNotEmpty()) sb.appendLine("响应 Content-Type: ${trace.contentType}")
            if (trace.error.isNotEmpty()) sb.appendLine("错误: ${trace.error}")
            if (trace.note.isNotEmpty()) sb.appendLine("备注: ${trace.note}")
            if (trace.responsePreview.isNotEmpty()) {
                sb.appendLine("响应预览:")
                trace.responsePreview.lines().forEach { sb.appendLine("  $it") }
            }
            val curl = buildCurl(trace)
            if (curl.isNotEmpty()) {
                sb.appendLine("cURL 复现命令:")
                curl.lines().forEach { sb.appendLine("  $it") }
            }
        }
        if (site.stageOutputs.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("---------- Spider 各阶段返回预览 ----------")
            site.stageOutputs.forEach { stage ->
                val line = StringBuilder()
                line.append("[${stage.label}] ${if (stage.ok) "成功" else "失败"} · ${stage.elapsedMs}ms")
                if (stage.error.isNotEmpty()) line.append(" · 错误: ${stage.error}")
                sb.appendLine(line.toString())
                sb.appendLine(stage.output.ifEmpty { "（空）" })
                sb.appendLine()
            }
        }
        sb.appendLine("日志生成时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())}")
        return sb.toString()
    }

    // ===== cURL =====

    fun buildCurl(trace: RequestTrace): String {
        val url = trace.url.ifEmpty { return "" }
        val sb = StringBuilder()
        sb.append("curl -X ").append(trace.method.ifEmpty { "GET" }).append(" '").append(shellQuote(url)).append("'")
        trace.headers.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            val idx = trimmed.indexOf(':')
            if (idx <= 0) return@forEach
            val name = trimmed.substring(0, idx).trim()
            if (isSkippedHeader(name)) return@forEach
            val value = trimmed.substring(idx + 1).trim()
            if (value.isEmpty()) return@forEach
            sb.append(" \\\n  -H '").append(shellQuote("$name: $value")).append("'")
        }
        if (trace.requestBody.isNotEmpty()) {
            sb.append(" \\\n  --data-raw '").append(shellQuote(trace.requestBody)).append("'")
        }
        return sb.toString()
    }

    private fun shellQuote(value: String): String = value.replace("'", "'\\''")

    // ===== Java Spider 骨架 =====

    fun buildJavaSpider(site: SiteCheckResult): String {
        val httpTraces = site.trace.filter { it.url.startsWith("http", true) }
        val homeTrace = site.trace.firstOrNull { it.url.startsWith("http", true) && it.stage == "首页" }
            ?: site.trace.firstOrNull { it.url.startsWith("http", true) && it.label.contains("首页") }
            ?: httpTraces.firstOrNull()
        val categoryTrace = site.trace.firstOrNull { it.url.startsWith("http", true) && it.stage == "分类" }
            ?: site.trace.firstOrNull { it.url.startsWith("http", true) && it.label.contains("分类") }
        val detailTrace = site.trace.firstOrNull { it.url.startsWith("http", true) && it.stage == "详情" }
            ?: site.trace.firstOrNull { it.url.startsWith("http", true) && it.label.contains("详情") }
        val searchTrace = site.trace.firstOrNull { it.url.startsWith("http", true) && it.stage == "搜索" }
            ?: site.trace.firstOrNull { it.url.startsWith("http", true) && it.label.contains("搜索") }

        val baseUrl = originOf(homeTrace?.url)
            .ifEmpty { originOf(httpTraces.firstOrNull()?.url) }
            .ifEmpty { "https://example.com" }
        val headerSource = homeTrace?.headers?.takeIf { it.isNotBlank() }
            ?: httpTraces.firstOrNull()?.headers.orEmpty()
        val headerLines = parseHeaderLines(headerSource).filterNot { isSkippedHeader(it.first) }

        val className = javaClassName(site.api)
        val homeUrl = homeTrace?.url?.takeIf { it.startsWith("http", true) } ?: baseUrl
        val categorySample = categoryTrace?.url.orEmpty()
        val detailSample = detailTrace?.url.orEmpty()
        val searchSample = searchTrace?.url.orEmpty()

        val categoryExpr = when {
            categorySample.isNotEmpty() && site.sampleClassId.isNotEmpty() ->
                javaUrlExpr(categorySample, site.sampleClassId, "URLEncoder.encode(tid, \"UTF-8\")")
            categorySample.isNotEmpty() -> javaString(categorySample)
            else -> "BASE_URL"
        }
        val detailExpr = when {
            detailSample.isNotEmpty() && site.sampleVideoId.isNotEmpty() ->
                javaUrlExpr(detailSample, site.sampleVideoId, "URLEncoder.encode(id, \"UTF-8\")")
            detailSample.isNotEmpty() -> javaString(detailSample)
            else -> "BASE_URL"
        }
        val searchExpr = if (searchSample.isNotEmpty()) {
            javaUrlExpr(searchSample, "庆余年", "URLEncoder.encode(key, \"UTF-8\")")
        } else {
            "BASE_URL + \"/search?wd=\" + URLEncoder.encode(key, \"UTF-8\")"
        }

        val categoryNote = when {
            categorySample.isNotEmpty() -> "已按抓到的分类 URL 生成，tid 已替换，页码/筛选参数按需调整"
            else -> "未抓到分类请求，请参考抓包日志补全 URL 与参数"
        }
        val detailNote = when {
            detailSample.isNotEmpty() -> "已按抓到的详情 URL 生成，id 已替换，播放线路解析需补全"
            else -> "未抓到详情请求，请参考抓包日志补全 URL"
        }
        val searchNote = when {
            searchSample.isNotEmpty() -> "已按抓到的搜索 URL 生成，关键词参数已替换为 key"
            else -> "未抓到搜索请求，请按实际搜索地址修改"
        }

        val headerPuts = if (headerLines.isEmpty()) {
            "        headers.put(\"User-Agent\", \"Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36\");"
        } else {
            headerLines.joinToString("\n") { (name, value) ->
                "        headers.put(${javaString(name)}, ${javaString(value)});"
            }
        }

        val requestComments = if (site.trace.isEmpty()) {
            " *  （本次无请求记录，建议先点「抓取完整请求日志」）"
        } else {
            site.trace.mapIndexed { index, trace ->
                val line = StringBuilder()
                line.append(" *  [${index + 1}] ${trace.method} ")
                if (trace.stage.isNotEmpty()) line.append("(${trace.stage}) ")
                line.append(if (trace.ok) "[成功]" else "[失败]")
                if (trace.status > 0) line.append(" HTTP ${trace.status}")
                line.append(" ${trace.url}")
                if (trace.requestBody.isNotEmpty()) {
                    line.append(" | body: ${trace.requestBody.replace("\n", " ").take(160)}")
                }
                " *  ${safeComment(line.toString().removePrefix(" *  "))}"
            }.joinToString("\n")
        }

        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val template = """
package com.github.catvod.spider;

import android.content.Context;
import com.github.catvod.crawler.Spider;
import com.github.catvod.net.OkHttp;
import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.HashMap;
import java.util.List;

/**
 * BlinkBox 根据真实抓包生成的 TVBox Spider 骨架
 * 站点: __NAME__ (key=__KEY__)
 * 原接口: __API__
 * 基础地址: __BASE_URL__
 * 生成时间: __TIME__
 *
 * 抓到的请求一览:
__REQUEST_COMMENTS__
 *
 * 使用说明:
 * 1. 各方法保留了抓到的请求地址/参数占位（tid / pg / id / key），按注释补齐解析即可。
 * 2. 依赖 TVBox 内置的 com.github.catvod.crawler.Spider、com.github.catvod.net.OkHttp、org.json。
 * 3. 编译成 JAR 后在配置里填写 jar 地址，api 填 csp___CLASS__。
 * 4. 详细请求头、请求体与响应预览请查看 BlinkBox 的「复制日志」全文。
 */
public class __CLASS__ extends Spider {

    private static final String BASE_URL = __BASE_URL_JAVA__;

    private Context mContext;
    private String ext = "";
    private final HashMap<String, String> headers = new HashMap<>();

    private void initHeaders() {
__HEADER_PUTS__
    }

    @Override
    public void init(Context context, String extend) {
        super.init(context, extend);
        this.mContext = context;
        this.ext = extend == null ? "" : extend;
        initHeaders();
    }

    private String get(String url) {
        return OkHttp.string(url, headers);
    }

    /** 首页：分类 + 推荐列表（字段名已按常见结构映射，请对照响应预览调整） */
    @Override
    public String homeContent(boolean filter) {
        try {
            String body = get(__HOME_URL_EXPR__);
            JSONObject root = new JSONObject(body);
            JSONArray classes = new JSONArray();
            JSONArray classArray = root.optJSONArray("class");
            if (classArray != null) {
                for (int i = 0; i < classArray.length(); i++) {
                    JSONObject item = classArray.optJSONObject(i);
                    if (item == null) continue;
                    JSONObject c = new JSONObject();
                    c.put("type_id", item.optString("type_id", item.optString("id", "")));
                    c.put("type_name", item.optString("type_name", item.optString("name", "")));
                    classes.put(c);
                }
            }
            JSONArray list = new JSONArray();
            JSONArray listArray = root.optJSONArray("list");
            if (listArray != null) {
                for (int i = 0; i < listArray.length(); i++) {
                    list.put(parseVideo(listArray.optJSONObject(i)));
                }
            }
            JSONObject result = new JSONObject();
            result.put("class", classes);
            result.put("list", list);
            return result.toString();
        } catch (Throwable e) {
            e.printStackTrace();
            return "";
        }
    }

    /** 分类页：__CATEGORY_NOTE__ */
    @Override
    public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend) {
        try {
            // 抓到的分类请求示例: __CATEGORY_SAMPLE__
            String url = __CATEGORY_URL_EXPR__;
            String body = get(url);
            JSONObject root = new JSONObject(body);
            JSONArray list = new JSONArray();
            JSONArray listArray = root.optJSONArray("list");
            if (listArray != null) {
                for (int i = 0; i < listArray.length(); i++) {
                    list.put(parseVideo(listArray.optJSONObject(i)));
                }
            }
            JSONObject result = new JSONObject();
            result.put("list", list);
            result.put("page", pg == null ? 1 : Integer.parseInt(pg));
            result.put("pagecount", 9999);
            result.put("limit", list.length());
            result.put("total", 9999);
            return result.toString();
        } catch (Throwable e) {
            e.printStackTrace();
            return "";
        }
    }

    /** 详情页：__DETAIL_NOTE__ */
    @Override
    public String detailContent(List<String> ids) {
        try {
            String id = ids == null || ids.isEmpty() ? "" : ids.get(0);
            // 抓到的详情请求示例: __DETAIL_SAMPLE__
            String url = __DETAIL_URL_EXPR__;
            String body = get(url);
            JSONObject root = new JSONObject(body);
            JSONObject item = null;
            JSONArray list = root.optJSONArray("list");
            if (list != null && list.length() > 0) item = list.optJSONObject(0);
            if (item == null) item = root;
            JSONObject vod = parseVideo(item);
            // TODO: 解析详情响应中的播放线路，拼成 TVBox 需要的 vod_play_from / vod_play_url
            // 例如: vod_play_from = "线路1"; vod_play_url = "第1集${'$'}url1#第2集${'$'}url2"
            JSONArray listOut = new JSONArray();
            listOut.put(vod);
            JSONObject result = new JSONObject();
            result.put("list", listOut);
            return result.toString();
        } catch (Throwable e) {
            e.printStackTrace();
            return "";
        }
    }

    /** 搜索：__SEARCH_NOTE__ */
    @Override
    public String searchContent(String key, boolean quick) {
        try {
            String url = __SEARCH_URL_EXPR__;
            String body = get(url);
            JSONObject root = new JSONObject(body);
            JSONArray list = new JSONArray();
            JSONArray listArray = root.optJSONArray("list");
            if (listArray != null) {
                for (int i = 0; i < listArray.length(); i++) {
                    list.put(parseVideo(listArray.optJSONObject(i)));
                }
            }
            JSONObject result = new JSONObject();
            result.put("list", list);
            return result.toString();
        } catch (Throwable e) {
            e.printStackTrace();
            return "";
        }
    }

    /** 统一把上游字段映射成 TVBox 字段，请按抓包响应里的真实字段名补充 */
    private JSONObject parseVideo(JSONObject item) throws Exception {
        JSONObject vod = new JSONObject();
        if (item == null) return vod;
        vod.put("vod_id", item.optString("vod_id", item.optString("id", "")));
        vod.put("vod_name", item.optString("vod_name", item.optString("name", "")));
        vod.put("vod_pic", item.optString("vod_pic", item.optString("pic", "")));
        vod.put("vod_remarks", item.optString("vod_remarks", item.optString("remarks", "")));
        // TODO: 详情接口补充 vod_content / vod_type / vod_year / vod_actor / vod_director / vod_play_from / vod_play_url
        return vod;
    }
}
"""
        return template
            .replace("__NAME__", safeComment(site.name.ifBlank { site.key }))
            .replace("__KEY__", safeComment(site.key))
            .replace("__API__", safeComment(site.api.ifBlank { "-" }))
            .replace("__BASE_URL__", safeComment(baseUrl))
            .replace("__TIME__", now)
            .replace("__REQUEST_COMMENTS__", requestComments)
            .replace("__CLASS__", className)
            .replace("__BASE_URL_JAVA__", javaString(baseUrl))
            .replace("__HEADER_PUTS__", headerPuts)
            .replace("__HOME_URL_EXPR__", javaString(homeUrl))
            .replace("__CATEGORY_NOTE__", safeComment(categoryNote))
            .replace("__CATEGORY_SAMPLE__", safeComment(categorySample.ifEmpty { "（未抓到）" }))
            .replace("__CATEGORY_URL_EXPR__", categoryExpr)
            .replace("__DETAIL_NOTE__", safeComment(detailNote))
            .replace("__DETAIL_SAMPLE__", safeComment(detailSample.ifEmpty { "（未抓到）" }))
            .replace("__DETAIL_URL_EXPR__", detailExpr)
            .replace("__SEARCH_NOTE__", safeComment(searchNote))
            .replace("__SEARCH_URL_EXPR__", searchExpr)
    }

    // ===== 工具方法 =====

    /** 按 JarLoader 的规则生成类名：api 含 csp_ 时取 csp_ 后面的部分，包名固定 com.github.catvod.spider */
    fun javaClassName(api: String): String {
        val raw = api.trim()
        val candidate = when {
            raw.contains("csp_") -> raw.substringAfter("csp_")
            raw.contains(".") -> raw.substringAfterLast('.')
            raw.isNotEmpty() -> raw
            else -> "SpiderDemo"
        }
        val cleaned = candidate.replace(Regex("[^A-Za-z0-9_]"), "")
        if (cleaned.isEmpty()) return "SpiderDemo"
        return if (cleaned.first().isDigit()) "Spider$cleaned" else cleaned
    }

    private fun typeLabel(type: Int): String = when (type) {
        0 -> "XML 接口"
        1 -> "JSON 接口"
        3 -> "Spider 爬虫"
        4 -> "JSON 爬虫扩展"
        else -> "未知类型"
    }

    private fun originOf(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val match = Regex("^(https?://[^/?#]+)", RegexOption.IGNORE_CASE).find(url.trim())
        return match?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun parseHeaderLines(raw: String): List<Pair<String, String>> {
        if (raw.isBlank()) return emptyList()
        val result = ArrayList<Pair<String, String>>()
        raw.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) return@forEach
            val name = line.substring(0, idx).trim()
            val value = line.substring(idx + 1).trim()
            if (name.isNotEmpty() && value.isNotEmpty()) result.add(name to value)
        }
        return result
    }

    private fun isSkippedHeader(name: String): Boolean {
        return name.equals("Host", true) ||
            name.equals("Connection", true) ||
            name.equals("Content-Length", true) ||
            name.equals("Accept-Encoding", true) ||
            name.equals("Transfer-Encoding", true)
    }

    /** 把 URL 中的抓包样本值替换成 Java 变量表达式，方便直接拼参数 */
    private fun javaUrlExpr(url: String, sampleValue: String, javaExpr: String): String {
        if (sampleValue.isEmpty()) return javaString(url)
        val candidates = ArrayList<String>()
        candidates.add(sampleValue)
        try {
            val encoded = URLEncoder.encode(sampleValue, "UTF-8")
            if (encoded.isNotEmpty() && encoded != sampleValue) candidates.add(encoded)
        } catch (_: Throwable) {
        }
        for (candidate in candidates) {
            val index = url.indexOf(candidate)
            if (index >= 0) {
                val prefix = url.substring(0, index)
                val suffix = url.substring(index + candidate.length)
                val sb = StringBuilder()
                if (prefix.isNotEmpty()) sb.append(javaString(prefix)).append(" + ")
                sb.append(javaExpr)
                if (suffix.isNotEmpty()) sb.append(" + ").append(javaString(suffix))
                return sb.toString()
            }
        }
        return javaString(url)
    }

    private fun javaString(value: String): String {
        val sb = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    /** 避免生成的注释被内容中的特殊字符截断 */
    private fun safeComment(value: String): String {
        return value.replace("\r", " ")
            .replace("\n", " ")
            .replace("*/", "* /")
            .take(4000)
    }
}
