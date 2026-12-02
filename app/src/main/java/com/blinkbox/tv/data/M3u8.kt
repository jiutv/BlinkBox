package com.blinkbox.tv.data

import android.util.Log
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * M3U8 去广告引擎（移植自 AVBox）。
 *
 * 处理思路：
 * 1. 少数派 URL 过滤：同一播放列表里重复度最高的分片前缀视为正片，其余视为广告；
 * 2. 规则清洗：按配置的 ads 规则、广告域名、广告关键路径、SCTE/CUE 标记剔除分片；
 * 3. 分片组清洗：按 DISCONTINUITY 分组，剔除短小且带广告特征的分组；
 * 4. 精度/帧率特征：广告分片常与正片的时长精度或帧率不一致，按分组剔除；
 * 5. 兜底：删除比例过高或结果不可播放时返回原片。
 *
 * 对外只暴露 [updateAds]、[purify]、[isAd]。[currentAdCount] 记录最近一次净化删除的分片数。
 */
object M3u8 {
    private const val TAG = "M3u8"

    private const val TAG_DISCONTINUITY = "#EXT-X-DISCONTINUITY"
    private const val TAG_MEDIA_DURATION = "#EXTINF"
    private const val TAG_ENDLIST = "#EXT-X-ENDLIST"
    private const val TAG_KEY = "#EXT-X-KEY"
    private const val TAG_MAP = "#EXT-X-MAP"
    private const val TAG_CUE_OUT = "#EXT-X-CUE-OUT"
    private const val TAG_CUE_IN = "#EXT-X-CUE-IN"
    private const val TAG_DATERANGE = "#EXT-X-DATERANGE"

    private const val MAX_FRAME_RATE_AD_BLOCK_SIZE = 12
    private const val TIMES_NO_AD = 15

    private val REGEX_X_DISCONTINUITY = Pattern.compile("#EXT-X-DISCONTINUITY[\\s\\S]*?(?=#EXT-X-DISCONTINUITY|$)")
    private val REGEX_MEDIA_DURATION = Pattern.compile(TAG_MEDIA_DURATION + ":([\\d\\.]+)\\b")
    private val REGEX_URI = Pattern.compile("URI=\"(.+?)\"")

    private val REGEX_AD_SEGMENT_URI = Pattern.compile(
        "(?i)(^|[/?&=_.-])(ads?|adv|advert(ise(ment)?)?|commercial|preroll|pre-roll|midroll|mid-roll|postroll|post-roll|sponsor|scte|vast|vmap|interstitial|bumper)([/?&=_.-]|\$)"
    )

    private val AD_DOMAIN_KEYWORDS = arrayOf(
        "adservice", "adserver", "adsystem", "doubleclick", "googlesyndication",
        "advertising", "2mdn.net", "moatads", "scorecardresearch", "quantserve"
    )

    private val FRAME_RATE_FEATURES: Map<Int, Set<BigDecimal>> = prepareFrameRateFeatures()

    private val ABSOLUTE_URI = Regex("^[A-Za-z][A-Za-z0-9+.\\-]*:")

    private val patternCache = ConcurrentHashMap<String, Pattern>()

    /** 最近一次 [purify] 删除的分片数量。 */
    @JvmField
    var currentAdCount: Int = 0

    private enum class RuleKind { TAG, DURATION, URL }

    private class AdRule(
        val raw: String,
        val kind: RuleKind,
        val pattern: Pattern?,
    )

    @Volatile
    private var adRules: List<AdRule> = emptyList()

    /**
     * 配置 ads 规则。
     *
     * - 含 `#EXT-X-DISCONTINUITY` / `#EXTINF` 的规则按原始正则匹配分片组；
     * - 可解析为数字的规则按首/尾分片时长前缀匹配（以 `-` 开头时匹配最后一段时长）；
     * - 其余规则作为分片 URL 规则：含 `*` / `?` 时按通配符处理，否则按正则处理（不区分大小写）。
     */
    @JvmStatic
    fun updateAds(rules: List<String>) {
        adRules = compileRules(rules)
    }

    /**
     * 判断某个媒体地址是否为广告地址。
     *
     * @param baseUrl 当前播放列表地址，用于把相对地址解析成绝对地址
     * @param url     待判断的地址（可为相对地址）
     */
    @JvmStatic
    fun isAd(baseUrl: String, url: String): Boolean {
        val absolute = resolveUrl(baseUrl, url)
        if (absolute.isEmpty()) return false
        return matchesUrlRule(absolute) || hasAdDomain(absolute) || isAdSegmentUri(absolute)
    }

    /**
     * 净化 m3u8 文本。
     *
     * @param content m3u8 原文
     * @param baseUrl 播放列表地址，用于解析相对分片 / KEY / MAP 地址
     * @return 净化后的完整 m3u8；输入非法或处理异常时返回 null（调用方应回退原片）；
     *         未检测到广告时原样返回 [content]，此时 [currentAdCount] 为 0
     */
    @JvmStatic
    fun purify(content: String?, baseUrl: String): String? {
        currentAdCount = 0
        val start = System.currentTimeMillis()
        var text = content ?: return null
        if (text.isEmpty()) return null
        if (text.startsWith("\ufeff")) text = text.substring(1)
        if (!text.startsWith("#EXTM3U")) return null

        return try {
            val totalSegments = countSegments(text)

            var result: String? = removeMinorityUrl(baseUrl, text)
            result = if (result != null && currentAdCount > 0) get(baseUrl, result) else get(baseUrl, text)
            result = keepVodEndList(text, result)

            if (totalSegments > 0 && currentAdCount > totalSegments * 0.5) {
                Log.e(TAG, "removed too many segments $currentAdCount/$totalSegments, using original")
                currentAdCount = 0
                result = text
            }
            if (currentAdCount > 0 && !isPlayableMediaPlaylist(result)) {
                Log.e(TAG, "invalid playlist after ad removal, using original")
                currentAdCount = 0
                result = text
            }

            if (currentAdCount == 0) {
                text
            } else {
                Log.i(TAG, "cost ${System.currentTimeMillis() - start}ms, removed $currentAdCount segments")
                result
            }
        } catch (th: Throwable) {
            Log.e(TAG, "purify failed, fallback to original", th)
            currentAdCount = 0
            null
        }
    }

    private fun compileRules(rawRules: List<String>): List<AdRule> {
        val out = ArrayList<AdRule>()
        for (raw in rawRules) {
            val rule = raw.trim()
            if (rule.isEmpty()) continue
            when {
                rule.contains(TAG_DISCONTINUITY) || rule.contains(TAG_MEDIA_DURATION) -> {
                    if (canCompile(rule)) out.add(AdRule(rule, RuleKind.TAG, null))
                }

                isDurationRule(rule) -> out.add(AdRule(rule, RuleKind.DURATION, null))

                else -> {
                    val regex = wildcardToRegex(rule)
                    val pattern = runCatching {
                        Pattern.compile(regex, Pattern.CASE_INSENSITIVE)
                    }.getOrNull() ?: runCatching {
                        Pattern.compile(Pattern.quote(rule), Pattern.CASE_INSENSITIVE)
                    }.getOrNull()
                    if (pattern != null) out.add(AdRule(rule, RuleKind.URL, pattern))
                }
            }
        }
        return out
    }

    private fun canCompile(regex: String): Boolean =
        runCatching { Pattern.compile(regex) }.isSuccess

    private fun isDurationRule(rule: String): Boolean = rule.toDoubleOrNull() != null

    private fun wildcardToRegex(rule: String): String {
        val hasRegexMeta = rule.any {
            it == '(' || it == ')' || it == '[' || it == ']' || it == '{' || it == '}' ||
                it == '\\' || it == '|' || it == '^' || it == '$' || it == '+'
        }
        if (hasRegexMeta || (!rule.contains('*') && !rule.contains('?'))) return rule
        val sb = StringBuilder()
        for (c in rule) {
            when {
                c == '*' -> sb.append(".*")
                c == '?' -> sb.append('.')
                c.isLetterOrDigit() || c == '_' -> sb.append(c)
                else -> sb.append('\\').append(c)
            }
        }
        return sb.toString()
    }

    private fun matchesUrlRule(url: String): Boolean {
        for (rule in adRules) {
            if (rule.kind == RuleKind.URL && rule.pattern != null && rule.pattern.matcher(url).find()) {
                return true
            }
        }
        return false
    }

    private fun pattern(regex: String, flags: Int = 0): Pattern {
        val key = if (flags == 0) regex else "$flags:$regex"
        return patternCache.getOrPut(key) { Pattern.compile(regex, flags) }
    }

    private fun split(content: String, delimiterRegex: String): List<String> =
        pattern(delimiterRegex).split(content).toList()

    private fun countSegments(content: String): Int {
        var total = 0
        for (line in split(content, if (content.contains("\r\n")) "\r\n" else "\n")) {
            if (line.isNotEmpty() && line[0] != '#') total += 1
        }
        return total
    }

    private fun maxPercent(preUrlMap: HashMap<String, Int>): Double {
        var maxTimes = 0
        var totalTimes = 0
        for (entry in preUrlMap.entries) {
            if (entry.value > maxTimes) {
                maxTimes = entry.value
            }
            totalTimes += entry.value
        }
        return maxTimes * 1.0 / (totalTimes * 1.0)
    }

    private fun removeMinorityUrl(baseUrl: String, content: String): String? {
        val linesplit = if (content.contains("\r\n")) "\r\n" else "\n"
        val lines = split(content, linesplit)

        var totalSegments = 0
        for (line in lines) {
            if (line.isNotEmpty() && line[0] != '#') {
                totalSegments += 1
            }
        }

        val preUrlMap = HashMap<String, Int>()
        for (line in lines) {
            if (line.isEmpty() || line[0] == '#') {
                continue
            }
            val absoluteUrl = toAbsoluteUrl(baseUrl, line)
            val ilast = absoluteUrl.lastIndexOf('.')
            if (ilast <= 4) {
                continue
            }
            val preUrl = absoluteUrl.substring(0, ilast - 4)
            val cnt = preUrlMap[preUrl]
            if (cnt != null) {
                preUrlMap[preUrl] = cnt + 1
            } else {
                preUrlMap[preUrl] = 1
            }
        }
        if (preUrlMap.size <= 1) return null
        var domainFiltering = false
        if (maxPercent(preUrlMap) < 0.8) {
            preUrlMap.clear()
            for (line in lines) {
                if (line.isEmpty() || line[0] == '#') {
                    continue
                }
                val absoluteUrl = toAbsoluteUrl(baseUrl, line)
                if (!absoluteUrl.startsWith("http://") && !absoluteUrl.startsWith("https://")) {
                    return null
                }
                val ifirst = absoluteUrl.indexOf('/', 9)
                if (ifirst <= 0) {
                    continue
                }
                val preUrl = absoluteUrl.substring(0, ifirst)
                val cnt = preUrlMap[preUrl]
                if (cnt != null) {
                    preUrlMap[preUrl] = cnt + 1
                } else {
                    preUrlMap[preUrl] = 1
                }
            }
            if (preUrlMap.size <= 1) return null
            if (maxPercent(preUrlMap) < 0.8) {
                return null
            }
            var allDomainsExceedThreshold = true
            for (count in preUrlMap.values) {
                if (count <= TIMES_NO_AD) {
                    allDomainsExceedThreshold = false
                    break
                }
            }
            if (allDomainsExceedThreshold) return null
            domainFiltering = true
        }

        var maxTimes = 0
        var maxTimesPreUrl = ""
        for (entry in preUrlMap.entries) {
            if (entry.value > maxTimes) {
                maxTimesPreUrl = entry.key
                maxTimes = entry.value
            }
        }
        if (maxTimes == 0) return null

        Log.i(TAG, "url pattern count ${preUrlMap.size}, maxTimes $maxTimes, total $totalSegments")

        val filtered = StringBuilder()
        val pendingSegmentTags = ArrayList<String>()
        for (i in lines.indices) {
            val item = lines[i].trim { it <= ' ' }
            if (item.isEmpty()) {
                if (pendingSegmentTags.isEmpty()) appendLine(filtered, lines[i], linesplit)
                else pendingSegmentTags.add(lines[i])
                continue
            }
            if (item[0] == '#') {
                val output = if (hasUriAttribute(item)) resolveUriLine(baseUrl, lines[i]) else lines[i]
                if (isSegmentTag(item)) pendingSegmentTags.add(output)
                else {
                    flush(filtered, pendingSegmentTags, linesplit)
                    appendLine(filtered, output, linesplit)
                }
                continue
            }

            val absoluteUrl = toAbsoluteUrl(baseUrl, lines[i])
            if (shouldKeepMediaUrl(absoluteUrl, domainFiltering, maxTimesPreUrl, preUrlMap)) {
                flush(filtered, pendingSegmentTags, linesplit)
                appendLine(filtered, absoluteUrl, linesplit)
            } else {
                pendingSegmentTags.clear()
                currentAdCount += 1
            }
        }

        if (totalSegments > 0 && currentAdCount > totalSegments * 0.3) {
            Log.i(TAG, "suspicious ad count $currentAdCount/$totalSegments, skipping url filtering")
            currentAdCount = 0
            return null
        }

        return normalizeMediaPlaylist(filtered.toString())
    }

    private fun shouldKeepMediaUrl(
        absoluteUrl: String,
        domainFiltering: Boolean,
        maxTimesPreUrl: String,
        preUrlMap: HashMap<String, Int>,
    ): Boolean {
        if (!domainFiltering) return absoluteUrl.startsWith(maxTimesPreUrl)
        val ifirst = absoluteUrl.indexOf('/', 9)
        val domain = if (ifirst > 0) absoluteUrl.substring(0, ifirst) else absoluteUrl
        val cnt = preUrlMap[domain]
        return domain == maxTimesPreUrl || (cnt != null && cnt > TIMES_NO_AD)
    }

    private fun get(baseUrl: String, content: String): String {
        var line = resolveContent(baseUrl, content)
        line = clean(line)
        line = cleanCommonAdMarkers(line, baseUrl)
        if (hasEndList(line) && line.contains(TAG_DISCONTINUITY)) {
            line = cleanDecimalPrecisionGroups(line)
            line = cleanFrameRateGroups(line)
        }
        return cleanDiscontinuityGroups(line)
    }

    private fun clean(line: String): String {
        val rules = adRules
        var result = line
        var needScan = false
        for (ad in rules) {
            when (ad.kind) {
                RuleKind.TAG -> if (ad.raw.contains(TAG_DISCONTINUITY) || ad.raw.contains(TAG_MEDIA_DURATION)) {
                    result = scanAd(result, ad.raw)
                }

                RuleKind.DURATION -> needScan = true
                RuleKind.URL -> Unit
            }
        }
        return if (needScan) scan(result) else result
    }

    private fun cleanDecimalPrecisionGroups(content: String): String {
        val groups = buildDiscontinuityGroups(split(content, "\\n"))
        if (groups.size < 2) return content

        val precisionCounts = HashMap<Int, Int>()
        var totalSegments = 0
        for (group in groups) {
            for (raw in group.lines) {
                val precision = decimalPrecision(raw)
                if (precision < 0) continue
                totalSegments += 1
                val count = precisionCounts[precision]
                precisionCounts[precision] = if (count == null) 1 else count + 1
            }
        }
        if (totalSegments < 8 || precisionCounts.size < 2) return content

        var majorPrecision = -1
        var majorCount = 0
        for (entry in precisionCounts.entries) {
            if (entry.value > majorCount) {
                majorPrecision = entry.key
                majorCount = entry.value
            }
        }
        if (majorPrecision < 0 || majorCount * 1.0 / totalSegments < 0.7) return content

        val removeGroups = BooleanArray(groups.size)
        var removableSegments = 0
        for (i in groups.indices) {
            val group = groups[i]
            if (i == groups.size - 1 || group.segmentCount == 0 || group.segmentCount > MAX_FRAME_RATE_AD_BLOCK_SIZE) continue

            val stats = decimalPrecisionStats(group, majorPrecision)
            if (stats.total > 0 && stats.mismatched == stats.total) {
                removeGroups[i] = true
                removableSegments += group.segmentCount
            }
        }

        if (removableSegments == 0 || removableSegments > adSegmentLimit(content) ||
            removableSegments > totalSegments * 0.3
        ) {
            return content
        }

        val sb = StringBuilder()
        var removedBlocks = 0
        for (i in groups.indices) {
            if (removeGroups[i]) {
                currentAdCount += groups[i].segmentCount
                removedBlocks += 1
            } else {
                groups[i].appendTo(sb)
            }
        }
        Log.i(TAG, "decimal precision detected: major=$majorPrecision, blocks=$removedBlocks, removed=$removableSegments")
        return normalizeMediaPlaylist(sb.toString())
    }

    private fun decimalPrecisionStats(group: Group, majorPrecision: Int): DecimalPrecisionStats {
        val stats = DecimalPrecisionStats()
        for (raw in group.lines) {
            val precision = decimalPrecision(raw)
            if (precision < 0) continue
            stats.total += 1
            if (precision != majorPrecision) stats.mismatched += 1
        }
        return stats
    }

    private fun decimalPrecision(line: String): Int {
        val start = extInfValueStart(line)
        if (start < 0) return -1
        val end = extInfValueEnd(line, start)
        val dot = line.indexOf('.', start)
        return if (dot < 0 || dot >= end) 0 else end - dot - 1
    }

    private fun cleanFrameRateGroups(content: String): String {
        val groups = buildDiscontinuityGroups(split(content, "\\n"))
        if (groups.size < 2) return content

        val masterFrameRate = findDominantFrameRate(groups)
        if (masterFrameRate == 0) return content

        var removableSegments = 0
        val removeGroups = BooleanArray(groups.size)
        for (i in groups.indices) {
            val group = groups[i]
            if (i == groups.size - 1 || group.segmentCount == 0 || group.segmentCount > MAX_FRAME_RATE_AD_BLOCK_SIZE) continue

            val stats = frameRateStats(group, masterFrameRate)
            if (stats.mismatched > 0 && stats.mismatched >= stats.matched) {
                removeGroups[i] = true
                removableSegments += group.segmentCount
            }
        }

        val segmentLimit = adSegmentLimit(content)
        if (removableSegments == 0 || removableSegments > segmentLimit) return content

        val sb = StringBuilder()
        var removedBlocks = 0
        for (i in groups.indices) {
            if (removeGroups[i]) {
                currentAdCount += groups[i].segmentCount
                removedBlocks += 1
            } else {
                groups[i].appendTo(sb)
            }
        }
        Log.i(TAG, "frame rate detected: master=$masterFrameRate, blocks=$removedBlocks, removed=$removableSegments")
        return normalizeMediaPlaylist(sb.toString())
    }

    private fun findDominantFrameRate(groups: List<Group>): Int {
        var count30 = 0
        var count25 = 0
        var count24 = 0
        for (group in groups) {
            for (raw in group.lines) {
                if (extInfValueStart(raw) < 0) continue
                val frameRate = exclusiveFrameRate(parseExtInfDuration(raw))
                if (frameRate == 30) count30 += 1
                else if (frameRate == 25) count25 += 1
                else if (frameRate == 24) count24 += 1
            }
        }

        val max = Math.max(count30, Math.max(count25, count24))
        if (max < 2) return 0
        if ((if (count30 == max) 1 else 0) + (if (count25 == max) 1 else 0) + (if (count24 == max) 1 else 0) != 1) return 0
        return if (count30 == max) 30 else (if (count25 == max) 25 else 24)
    }

    private fun frameRateStats(group: Group, masterFrameRate: Int): FrameRateStats {
        val stats = FrameRateStats()
        for (raw in group.lines) {
            if (extInfValueStart(raw) < 0) continue
            val frameRate = exclusiveFrameRate(parseExtInfDuration(raw))
            if (frameRate == masterFrameRate) stats.matched += 1
            else if (frameRate != 0) stats.mismatched += 1
        }
        return stats
    }

    private fun exclusiveFrameRate(duration: BigDecimal): Int {
        val is30 = isFrameAligned(duration, 30)
        val is25 = isFrameAligned(duration, 25)
        val is24 = isFrameAligned(duration, 24)
        if (is30 && !is25 && !is24) return 30
        if (is25 && !is30 && !is24) return 25
        if (is24 && !is30 && !is25) return 24
        return 0
    }

    private fun isFrameAligned(duration: BigDecimal?, frameRate: Int): Boolean {
        if (duration == null) return false
        val features = FRAME_RATE_FEATURES[frameRate] ?: return false
        val fraction = duration.remainder(BigDecimal.ONE).abs().stripTrailingZeros()
        return features.contains(fraction)
    }

    private fun prepareFrameRateFeatures(): Map<Int, Set<BigDecimal>> {
        val features = HashMap<Int, Set<BigDecimal>>()
        features[30] = createFrameRateFeatures(30, true)
        features[25] = createFrameRateFeatures(25, false)
        features[24] = createFrameRateFeatures(24, true)
        return features
    }

    private fun createFrameRateFeatures(frameRate: Int, includeNtsc: Boolean): Set<BigDecimal> {
        val features = HashSet<BigDecimal>()
        addFrameRateFeatures(features, frameRate.toDouble(), frameRate)
        if (includeNtsc) addFrameRateFeatures(features, frameRate / 1.001, frameRate * 10)
        return features
    }

    private fun addFrameRateFeatures(features: MutableSet<BigDecimal>, frameRate: Double, maxFrames: Int) {
        val rate = BigDecimal.valueOf(frameRate)
        for (frame in 1..maxFrames) {
            val fraction = BigDecimal.valueOf(frame.toLong())
                .divide(rate, 10, RoundingMode.HALF_UP)
                .remainder(BigDecimal.ONE)
            for (scale in 3..6) {
                val value = fraction.setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros()
                if (value.compareTo(BigDecimal.ZERO) != 0) features.add(value)
            }
        }
    }

    private fun parseExtInfDuration(line: String): BigDecimal {
        val start = extInfValueStart(line)
        if (start < 0) return BigDecimal.ZERO
        val end = extInfValueEnd(line, start)
        return try {
            BigDecimal(line.substring(start, end)).stripTrailingZeros()
        } catch (ignored: Exception) {
            BigDecimal.ZERO
        }
    }

    private fun extInfValueStart(line: String?): Int {
        if (line == null) return -1
        val length = line.length
        var start = 0
        while (start < length && line[start] <= ' ') start += 1
        if (!line.startsWith(TAG_MEDIA_DURATION, start)) return -1
        start += TAG_MEDIA_DURATION.length
        if (start >= length || line[start] != ':') return -1
        start += 1
        while (start < length && line[start] <= ' ') start += 1
        return if (start < length) start else -1
    }

    private fun extInfValueEnd(line: String, start: Int): Int {
        var end = line.indexOf(',', start)
        if (end < 0) end = line.length
        while (end > start && line[end - 1] <= ' ') end -= 1
        return end
    }

    private fun adSegmentLimit(content: String): Int {
        var totalDuration = BigDecimal.ZERO
        for (raw in split(content, "\\n")) totalDuration = totalDuration.add(parseExtInfDuration(raw))
        val totalMinutes = totalDuration.toDouble() / 60
        if (totalMinutes <= 30) return 18
        if (totalMinutes <= 60) return 24
        if (totalMinutes <= 90) return 30
        return 36
    }

    private class FrameRateStats {
        var matched = 0
        var mismatched = 0
    }

    private class DecimalPrecisionStats {
        var total = 0
        var mismatched = 0
    }

    private fun resolveContent(baseUrl: String, content: String): String {
        val normalized = content.replace(Regex("\r\n"), "\n")
        val sb = StringBuilder()
        for (line in split(normalized, "\n")) {
            sb.append(if (shouldResolve(line)) resolve(baseUrl, line.trim { it <= ' ' }) else line).append("\n")
        }
        return sb.toString()
    }

    private fun cleanCommonAdMarkers(line: String, baseUrl: String): String {
        val sb = StringBuilder()
        val pending = ArrayList<String>()
        var inAdBreak = false
        var changed = false

        for (raw in line.split("\n")) {
            val item = raw.trim { it <= ' ' }
            if (item.isEmpty()) {
                if (pending.isEmpty()) sb.append(raw).append("\n")
                else pending.add(raw)
                continue
            }
            if (item.startsWith("#")) {
                if (item.startsWith(TAG_CUE_IN)) {
                    if (inAdBreak || hasAdSignal(pending)) {
                        inAdBreak = false
                        pending.clear()
                        changed = true
                        continue
                    }
                }
                if (isAdBreakStart(item)) {
                    flush(sb, pending)
                    inAdBreak = true
                    pending.add(raw)
                    changed = true
                    continue
                }
                if (inAdBreak) {
                    pending.add(raw)
                    changed = true
                    continue
                }
                if (isStandaloneAdTag(item)) {
                    flush(sb, pending)
                    currentAdCount += 1
                    changed = true
                    continue
                }
                if (isSegmentTag(item) || isAdSignalTag(item)) {
                    pending.add(raw)
                } else {
                    flush(sb, pending)
                    sb.append(raw).append("\n")
                }
                continue
            }

            val absolute = resolveUrl(baseUrl, item)
            if (inAdBreak || hasAdSignal(pending) || isAdSegmentUri(absolute) ||
                hasAdDomain(absolute) || matchesUrlRule(absolute)
            ) {
                pending.clear()
                currentAdCount += 1
                changed = true
                continue
            }
            flush(sb, pending)
            sb.append(raw).append("\n")
        }

        if (!inAdBreak) flush(sb, pending)
        return if (changed) sb.toString() else line
    }

    private fun flush(sb: StringBuilder, pending: MutableList<String>) {
        for (line in pending) sb.append(line).append("\n")
        pending.clear()
    }

    private fun flush(sb: StringBuilder, pending: MutableList<String>, linesplit: String) {
        for (line in pending) appendLine(sb, line, linesplit)
        pending.clear()
    }

    private fun appendLine(sb: StringBuilder, line: String, linesplit: String) {
        sb.append(line).append(linesplit)
    }

    private fun hasAdSignal(pending: List<String>): Boolean {
        for (line in pending) {
            val item = line.trim { it <= ' ' }
            if (isAdBreakStart(item) || isAdSignalTag(item)) return true
        }
        return false
    }

    private fun isAdBreakStart(line: String): Boolean = line.startsWith(TAG_CUE_OUT)

    private fun isAdSignalTag(line: String): Boolean {
        if (line.startsWith("#EXT-OATCLS-SCTE35")) return true
        if (line.startsWith("#EXT-X-SCTE35")) return true
        if (line.startsWith("#EXT-X-SPLICEPOINT-SCTE35")) return true
        if (line.startsWith("#EXT-X-CUE")) return true
        if (line.startsWith("#EXT-X-ASSET")) return true
        if (line.startsWith("#EXT-X-VMAP-AD-BREAK")) return true
        if (line.startsWith("#EXT-X-AD")) return true
        if (line.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE")) return false
        return false
    }

    private fun isSegmentTag(line: String): Boolean {
        if (line.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE")) return false
        return line.startsWith(TAG_MEDIA_DURATION) || line.startsWith("#EXT-X-BYTERANGE") ||
            line.startsWith("#EXT-X-PROGRAM-DATE-TIME") || line.startsWith("#EXT-X-DISCONTINUITY") ||
            line.startsWith("#EXT-X-PART") || line.startsWith("#EXT-X-PRELOAD-HINT")
    }

    private fun isStandaloneAdTag(line: String): Boolean {
        if (!line.startsWith(TAG_DATERANGE)) return false
        return isAdLikeText(line) || line.contains("X-ASSET-URI") || line.contains("X-ASSET-LIST")
    }

    private fun isAdLikeText(line: String): Boolean {
        val lower = line.lowercase()
        return lower.contains("scte") || lower.contains("cue") || lower.contains("interstitial") ||
            lower.contains("vmap") || lower.contains("vast") || lower.contains("advert") ||
            lower.contains("commercial") || lower.contains("ad-") || lower.contains("ad_") ||
            lower.contains("ad.") || lower.contains("preroll") || lower.contains("midroll") ||
            lower.contains("postroll") || lower.contains("bumper")
    }

    private fun isAdSegmentUri(line: String): Boolean {
        return REGEX_AD_SEGMENT_URI.matcher(line).find()
    }

    private fun hasAdDomain(url: String): Boolean {
        val lower = url.lowercase()
        for (keyword in AD_DOMAIN_KEYWORDS) {
            if (lower.contains(keyword)) return true
        }
        return false
    }

    private fun cleanDiscontinuityGroups(content: String): String {
        val lines = split(content, "\n")
        val groups = buildDiscontinuityGroups(lines)
        if (groups.size < 3) return content
        val main = findMainGroup(groups)
        if (main == null || main.segmentCount < 3) return content

        val sb = StringBuilder()
        var changed = false
        for (group in groups) {
            if (shouldDropGroup(group, main)) {
                currentAdCount += group.segmentCount
                changed = true
                continue
            }
            group.appendTo(sb)
        }
        return if (changed) sb.toString() else content
    }

    private fun buildDiscontinuityGroups(lines: List<String>): List<Group> {
        val groups = ArrayList<Group>()
        var group = Group()
        for (raw in lines) {
            val line = raw.trim { it <= ' ' }
            if (line.startsWith(TAG_DISCONTINUITY) && group.hasMedia()) {
                groups.add(group)
                group = Group()
            }
            group.add(raw)
        }
        if (group.hasMedia() || group.lines.isNotEmpty()) groups.add(group)
        return groups
    }

    private fun findMainGroup(groups: List<Group>): Group? {
        var main: Group? = null
        for (group in groups) {
            if (group.segmentCount == 0) continue
            if (main == null || group.score() > main.score()) main = group
        }
        return main
    }

    private fun shouldDropGroup(group: Group, main: Group): Boolean {
        if (group === main || group.segmentCount == 0) return false

        val shortGroup = group.segmentCount <= 2 ||
            (main.totalDuration > 0 && group.totalDuration > 0 &&
                group.totalDuration < main.totalDuration * 0.18)

        val differentHost = main.host.isNotEmpty() && group.host.isNotEmpty() &&
            main.host != group.host

        val differentPath = main.pathPrefix.isNotEmpty() && group.pathPrefix.isNotEmpty() &&
            main.pathPrefix != group.pathPrefix

        val hasAdFeature = group.adLikeCount > 0 || hasAdDomain(group.host) ||
            isAdSegmentUri(group.pathPrefix)

        val adLike = hasAdFeature || differentHost || (group.segmentCount <= 2 && differentPath)

        return shortGroup && adLike
    }

    private fun hostOf(url: String): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return ""
        val start = url.indexOf("://") + 3
        val end = url.indexOf('/', start)
        return if (end > start) url.substring(start, end) else url.substring(start)
    }

    private fun pathPrefixOf(url: String): String {
        var clean = url
        val query = clean.indexOf('?')
        if (query >= 0) clean = clean.substring(0, query)
        val slash = clean.lastIndexOf('/')
        return if (slash > 0) clean.substring(0, slash + 1) else ""
    }

    private fun toAbsoluteUrl(baseUrl: String, url: String?): String {
        if (url == null) return ""
        val line = url.trim { it <= ' ' }.replace("\\/", "/")
        if (line.isEmpty() || line.startsWith("http://") || line.startsWith("https://")) return line
        return resolveUrl(baseUrl, line)
    }

    private fun hasUriAttribute(line: String): Boolean =
        line.startsWith(TAG_KEY) || line.startsWith(TAG_MAP)

    private fun resolveUriLine(baseUrl: String, line: String): String {
        val matcher = REGEX_URI.matcher(line)
        val value = if (matcher.find()) matcher.group(1) else null
        return if (value == null) line else line.replace(value, resolveUrl(baseUrl, value))
    }

    private fun normalizeMediaPlaylist(content: String): String {
        val sb = StringBuilder()
        var seenMedia = false
        var hasPendingDiscontinuity = false
        var pendingDiscontinuity = ""
        for (raw in content.replace(Regex("\r\n"), "\n").split("\n")) {
            val item = raw.trim { it <= ' ' }
            if (isDiscontinuityTag(item)) {
                if (seenMedia && !hasPendingDiscontinuity) {
                    pendingDiscontinuity = raw
                    hasPendingDiscontinuity = true
                }
                continue
            }
            if (hasPendingDiscontinuity) {
                if (item.isEmpty()) continue
                if (!item.startsWith(TAG_ENDLIST)) sb.append(pendingDiscontinuity).append("\n")
                hasPendingDiscontinuity = false
            }
            if (item.isEmpty() && sb.length == 0) continue
            sb.append(raw).append("\n")
            if (isMediaUriLine(item)) seenMedia = true
        }
        return sb.toString()
    }

    private fun isPlayableMediaPlaylist(content: String?): Boolean {
        if (content == null || !content.startsWith("#EXTM3U")) return false
        var mediaCount = 0
        var pendingExtInf = false
        for (raw in split(content.replace(Regex("\r\n"), "\n"), "\n")) {
            val line = raw.trim { it <= ' ' }
            if (line.isEmpty()) continue
            if (line.startsWith(TAG_MEDIA_DURATION)) {
                if (pendingExtInf) return false
                pendingExtInf = true
            } else if (isMediaUriLine(line)) {
                mediaCount += 1
                pendingExtInf = false
            } else if (line.startsWith(TAG_ENDLIST) && pendingExtInf) {
                return false
            }
        }
        return mediaCount > 0 && !pendingExtInf
    }

    private fun keepVodEndList(original: String, result: String?): String? {
        if (result == null) return null
        if (!hasEndList(original) || hasEndList(result)) return result
        return result + (if (result.endsWith("\n")) "" else "\n") + TAG_ENDLIST + "\n"
    }

    private fun hasEndList(content: String?): Boolean {
        if (content == null) return false
        for (raw in split(content.replace(Regex("\r\n"), "\n"), "\n")) {
            if (raw.trim { it <= ' ' }.startsWith(TAG_ENDLIST)) return true
        }
        return false
    }

    private fun isMediaUriLine(line: String): Boolean = line.isNotEmpty() && !line.startsWith("#")

    private fun isDiscontinuityTag(line: String): Boolean =
        line.startsWith(TAG_DISCONTINUITY) && !line.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE")

    private class Group {
        val lines = ArrayList<String>()
        var segmentCount = 0
        var adLikeCount = 0
        var totalDuration = 0.0
        var host = ""
        var pathPrefix = ""

        fun add(raw: String) {
            lines.add(raw)
            val line = raw.trim { it <= ' ' }
            val durationStart = extInfValueStart(line)
            if (durationStart >= 0) {
                val durationEnd = extInfValueEnd(line, durationStart)
                try {
                    totalDuration += line.substring(durationStart, durationEnd).toDouble()
                } catch (ignored: Exception) {
                    // 忽略无法解析的时长
                }
            }
            if (line.isEmpty() || line.startsWith("#")) {
                if (isAdSignalTag(line) || isStandaloneAdTag(line)) adLikeCount += 1
                return
            }
            segmentCount += 1
            if (isAdSegmentUri(line) || hasAdDomain(line) || matchesUrlRule(line)) adLikeCount += 1
            if (host.isEmpty()) host = hostOf(line)
            if (pathPrefix.isEmpty()) pathPrefix = pathPrefixOf(line)
        }

        fun hasMedia(): Boolean = segmentCount > 0

        fun appendTo(sb: StringBuilder) {
            for (line in lines) sb.append(line).append("\n")
        }

        fun score(): Double = if (totalDuration > 0) totalDuration else segmentCount.toDouble()
    }

    private fun scanAd(line: String, tagAd: String): String {
        val adPattern = runCatching { pattern(tagAd) }.getOrNull() ?: return line
        val matcher = adPattern.matcher(line)
        val needRemoveAd = ArrayList<String>()
        while (matcher.find()) {
            val group = matcher.group()
            val groupCleaned = group.replace(TAG_ENDLIST, "")
            val durationMatcher = REGEX_MEDIA_DURATION.matcher(group)
            var count = 0
            while (durationMatcher.find()) {
                count += 1
            }
            needRemoveAd.add(groupCleaned)
            currentAdCount += count
        }
        var result = line
        for (rem in needRemoveAd) {
            result = result.replace(rem, "")
        }
        return result
    }

    private fun scan(line: String): String {
        val durationRules = adRules.filter { it.kind == RuleKind.DURATION }
        if (durationRules.isEmpty()) return line
        val matcher = REGEX_X_DISCONTINUITY.matcher(line)
        val needRemoveAd = ArrayList<String>()
        while (matcher.find()) {
            val group = matcher.group()
            val groupCleaned = group.replace(TAG_ENDLIST, "")
            val durationMatcher = REGEX_MEDIA_DURATION.matcher(group)
            var first = BigDecimal.ZERO
            var last = BigDecimal.ZERO
            var total = BigDecimal.ZERO
            var count = 0
            while (durationMatcher.find()) {
                if (first == BigDecimal.ZERO) first = BigDecimal(durationMatcher.group(1))
                last = BigDecimal(durationMatcher.group(1))
                total = total.add(last)
                count += 1
            }

            val firstStr = first.toString()
            val lastStr = last.toString()
            val totalStr = total.toString()
            for (rule in durationRules) {
                val ad = rule.raw
                if (ad.startsWith("-")) {
                    val adClean = ad.substring(1)
                    if (lastStr.startsWith(adClean)) {
                        needRemoveAd.add(groupCleaned)
                        currentAdCount += count
                        break
                    }
                } else {
                    if (firstStr.startsWith(ad) || totalStr.startsWith(ad)) {
                        needRemoveAd.add(groupCleaned)
                        currentAdCount += count
                        break
                    }
                }
            }
        }
        var result = line
        for (rem in needRemoveAd) {
            result = result.replace(rem, "")
        }
        return result
    }

    private fun shouldResolve(line: String): Boolean {
        val item = line.trim { it <= ' ' }
        if (item.isEmpty()) return false
        return (!item.startsWith("#") && !item.startsWith("http")) || hasUriAttribute(item)
    }

    private fun resolve(baseUrl: String, line: String): String {
        return if (hasUriAttribute(line)) resolveUriLine(baseUrl, line) else resolveUrl(baseUrl, line)
    }

    /**
     * 把相对地址解析为基于 [baseUrl] 的绝对地址；已是绝对地址时原样返回。
     */
    private fun resolveUrl(baseUrl: String, url: String?): String {
        if (url == null) return ""
        // 部分爬虫 / JSON 序列化器会把 URI 里的 / 写成 \/（JSON 字符串转义），
        // 这里统一还原，否则 java.net.URI 会把反斜杠当作路径字符，最终拼出
        // https:\/\/host\/path 这种播放器无法识别的地址。
        val ref = url.trim { it <= ' ' }.replace("\\/", "/")
        if (ref.isEmpty()) return ref
        if (ABSOLUTE_URI.containsMatchIn(ref)) return ref
        val base = baseUrl.trim { it <= ' ' }
        if (base.isEmpty()) return ref
        if (ref.startsWith("//")) {
            val scheme = if (base.startsWith("http://")) "http" else "https"
            return "$scheme:$ref"
        }
        return try {
            URI(base).resolve(ref).toString()
        } catch (ignored: Exception) {
            fallbackResolve(base, ref)
        }
    }

    private fun fallbackResolve(base: String, ref: String): String {
        if (ref.startsWith("/")) {
            val schemeEnd = base.indexOf("://")
            if (schemeEnd > 0) {
                val hostEnd = base.indexOf('/', schemeEnd + 3)
                val origin = if (hostEnd > 0) base.substring(0, hostEnd) else base
                return origin + ref
            }
            return ref
        }
        var cut = base.length
        val query = base.indexOf('?')
        if (query >= 0) cut = minOf(cut, query)
        val hash = base.indexOf('#')
        if (hash >= 0) cut = minOf(cut, hash)
        val clean = base.substring(0, cut)
        val schemeEnd = clean.indexOf("://")
        val hostEnd = if (schemeEnd >= 0) clean.indexOf('/', schemeEnd + 3) else -1
        val slash = clean.lastIndexOf('/')
        val prefix = when {
            hostEnd < 0 -> if (clean.endsWith("/")) clean else "$clean/"
            slash > hostEnd -> clean.substring(0, slash + 1)
            else -> clean.substring(0, hostEnd + 1)
        }
        return prefix + ref
    }
}
