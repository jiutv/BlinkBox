package com.github.tvbox.osc.util

import android.content.ClipboardManager
import android.content.Context
import com.orhanobut.hawk.Hawk

/**
 * 智能剪贴板识别：从剪贴板文本中提取可搜索的片名或可直接打开的链接。
 * 已识别过的文本会记录下来，避免同一内容反复弹窗。
 */
object ClipboardHelper {

    private const val KEY_LAST_HANDLED = "clipboard_last_handled_v1"
    private const val MAX_RAW_LENGTH = 500
    private const val MAX_KEYWORD_LENGTH = 40

    private val URL_REGEX = Regex("https?://[^\\s，。；、\"'<>]+")
    private val BOOK_TITLE_REGEX = Regex("[《「【]([^》」】]{1,40})[》」】]")
    private val SHARE_NOISE_REGEX = Regex(
        "(复制|打开|点击|下载|观看|链接|地址|免费观看|在线观看|百度网盘|夸克|提取码|更多精彩|豆瓣|评分|全\\d+集|更新至|http|www|app|txt|epub|pdf)",
        RegexOption.IGNORE_CASE
    )

    data class Candidate(val raw: String, val keyword: String, val url: String?) {
        val isUrl: Boolean get() = !url.isNullOrEmpty()
    }

    fun read(context: Context): String? {
        return try {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null
            val clip = manager.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            clip.getItemAt(0).coerceToText(context)?.toString()?.trim()
        } catch (ignored: Throwable) {
            null
        }
    }

    /** 标记该文本已处理（应用自己写入剪贴板时也调用，避免误弹） */
    fun markHandled(text: String?) {
        if (text.isNullOrBlank()) return
        try {
            Hawk.put(KEY_LAST_HANDLED, text.trim())
        } catch (ignored: Throwable) {
        }
    }

    /** 识别剪贴板文本；无有效内容或已处理过时返回 null */
    fun detect(context: Context): Candidate? {
        val raw = read(context)?.trim().orEmpty()
        if (raw.isEmpty() || raw.length > MAX_RAW_LENGTH) return null
        val last: String = Hawk.get(KEY_LAST_HANDLED, "")
        if (raw == last) return null
        val url = URL_REGEX.find(raw)?.value?.trimEnd(')', '）', '，', '。', '；', ',', '.', '!', '?')
        val keyword = extractKeyword(raw, url)
        if (keyword.isEmpty() && url.isNullOrEmpty()) return null
        return Candidate(raw, keyword, url)
    }

    private fun extractKeyword(raw: String, url: String?): String {
        // 1. 书名号 / 引号里的片名优先
        BOOK_TITLE_REGEX.find(raw)?.groupValues?.getOrNull(1)?.trim()?.let { title ->
            if (title.length >= 2 && !URL_REGEX.containsMatchIn(title)) return title
        }
        // 2. 链接文本：尝试取路径最后一段作为片名
        if (url != null) {
            val last = url.trimEnd('/').substringAfterLast('/', "")
                .substringBefore('?')
                .substringBefore('#')
                .substringBeforeLast('.')
                .replace(Regex("[_\\-+]"), " ")
                .trim()
            if (last.length in 2..MAX_KEYWORD_LENGTH && !last.matches(Regex("\\d+"))) return last
            return ""
        }
        // 3. 纯文本：去掉分享噪音后取前段
        val cleaned = SHARE_NOISE_REGEX.replace(raw, " ")
            .replace(Regex("[\\r\\n\\t]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ':', '：', '-', '|', '·', '。', '，', ',', '.', '!', '！')
        if (cleaned.length !in 2..MAX_KEYWORD_LENGTH) return ""
        return cleaned
    }
}
