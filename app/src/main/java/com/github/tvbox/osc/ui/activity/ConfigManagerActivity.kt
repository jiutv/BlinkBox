package com.github.tvbox.osc.ui.activity

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.util.AppManager
import com.github.tvbox.osc.util.ConfigHealthChecker
import com.github.tvbox.osc.util.ConfigHealthChecker.ConfigCheckResult
import com.github.tvbox.osc.util.ConfigHealthChecker.ConfigHealthSnapshot
import com.github.tvbox.osc.util.ConfigHealthChecker.LiveCheckResult
import com.github.tvbox.osc.util.ConfigHealthChecker.RequestTrace
import com.github.tvbox.osc.util.ConfigHealthChecker.SiteCheckResult
import com.github.tvbox.osc.util.ConfigHealthChecker.SiteHealthSnapshot
import com.github.tvbox.osc.util.ConfigHealthStore
import com.github.tvbox.osc.util.ConfigUpdateManager
import com.github.tvbox.osc.util.ConfigUpdateManager.PendingUpdate
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.RequestLogExporter
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.hjq.permissions.OnPermissionCallback
import com.hjq.permissions.Permission
import com.hjq.permissions.XXPermissions
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * 配置管理：点播 / 直播 两个标签页，列表展示历史配置，支持启用、复制、删除与新增。
 */
class ConfigManagerActivity : ComposeActivity() {

    companion object {
        private const val REQUEST_LOCAL_CONFIG = 2001
        private const val TAB_VOD = 0
        private const val TAB_LIVE = 1
    }

    private var tab by mutableStateOf(TAB_VOD)
    private var vodList by mutableStateOf<List<String>>(emptyList())
    private var liveList by mutableStateOf<List<String>>(emptyList())
    private var currentVod by mutableStateOf("")
    private var currentLive by mutableStateOf("")
    private var addVisible by mutableStateOf(false)
    private var addText by mutableStateOf("")
    private var menuItem by mutableStateOf<String?>(null)

    // 健康检查与订阅更新状态
    private var healthVersion by mutableStateOf(0)
    private var checkingUrl by mutableStateOf<String?>(null)
    private var checkProgressDone by mutableStateOf(0)
    private var checkProgressTotal by mutableStateOf(0)
    private var checkProgressText by mutableStateOf("")
    private var reportUrl by mutableStateOf<String?>(null)
    private var detailSite by mutableStateOf<SiteCheckResult?>(null)
    private var pendingUpdates by mutableStateOf<Map<String, PendingUpdate>>(emptyMap())
    private var autoHours by mutableStateOf(12)
    private var capturingSiteKey by mutableStateOf<String?>(null)
    private var javaDialogVisible by mutableStateOf(false)
    private var javaDialogCode by mutableStateOf("")

    private val handler = Handler(Looper.getMainLooper())

    override fun init() {
        super.init()
        loadData()
        refreshHealthState()
    }

    override fun onResume() {
        super.onResume()
        loadData()
        refreshHealthState()
        ConfigUpdateManager.autoCheckIfDue { refreshHealthState() }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    // ===== 数据 =====

    private fun loadData() {
        currentVod = Hawk.get(HawkConfig.API_URL, "")
        currentLive = Hawk.get(HawkConfig.LIVE_API_URL, "")
        vodList = mergeList(Hawk.get(HawkConfig.API_HISTORY, ArrayList<String>()), currentVod)
        liveList = mergeList(Hawk.get(HawkConfig.LIVE_API_HISTORY, ArrayList<String>()), currentLive)
    }

    private fun mergeList(history: ArrayList<String>, current: String): List<String> {
        val result = ArrayList<String>()
        for (item in history) {
            val value = item.trim()
            if (value.isNotEmpty() && !result.contains(value)) result.add(value)
        }
        if (current.isNotEmpty() && !result.contains(current)) result.add(0, current)
        return result
    }

    private fun applyVodUrl(newApi: String) {
        val oldApi = Hawk.get(HawkConfig.API_URL, "")
        if (newApi.isNotEmpty() && !HistoryHelper.isApiLineHistory(newApi)) {
            HistoryHelper.clearApiLineList()
        }
        Hawk.put(HawkConfig.API_URL, newApi)
        loadData()
        if (newApi.isNotEmpty() && oldApi != newApi) scheduleReload()
    }

    private fun applyLiveUrl(newApi: String) {
        Hawk.put(HawkConfig.LIVE_API_URL, newApi)
        loadData()
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_LIVE_API_URL_CHANGE, newApi))
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_LIVE_SOURCE_CHANGE))
    }

    /** 跟随点播源：清空独立直播地址，直播时使用点播配置里内置的 lives */
    private fun switchToFollowVod() {
        if (currentVod.isEmpty()) {
            toast("请先添加点播源")
            return
        }
        if (currentLive.isEmpty()) return
        applyLiveUrl("")
        toast("已切换为跟随点播源内置的直播源")
    }

    private fun scheduleReload() {
        toast("配置已切换,即将重新加载!")
        try {
            SourceViewModel.clearRuntimeCache()
        } catch (th: Throwable) {
            th.printStackTrace()
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            if (isFinishing) return@postDelayed
            AppManager.getInstance().finishActivity(HomeActivity::class.java)
            AppManager.getInstance().finishActivity(SettingActivity::class.java)
            jumpActivity(HomeActivity::class.java)
            finish()
        }, 1500)
    }

    // ===== 交互 =====

    private fun switchTo(item: String) {
        if (tab == TAB_VOD) {
            if (item != currentVod) applyVodUrl(item)
        } else {
            if (item != currentLive) applyLiveUrl(item)
        }
    }

    private fun copyItem(item: String) {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("config", item))
        toast("已复制")
        menuItem = null
    }

    private fun copyText(text: String, message: String = "已复制") {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText("BlinkBox", text))
        toast(message)
    }

    /** 复制单个站点的完整请求日志（站点字段 + 全部请求参数/响应预览 + cURL） */
    private fun copySiteLog(site: SiteCheckResult) {
        val text = RequestLogExporter.buildLogText(site, reportUrl.orEmpty())
        copyText(text, "已复制请求日志（${site.trace.size} 条请求）")
    }

    /** 根据抓包结果生成 Java Spider 骨架并弹窗预览 */
    private fun showJavaForSite(site: SiteCheckResult) {
        javaDialogCode = RequestLogExporter.buildJavaSpider(site)
        javaDialogVisible = true
    }

    /** 对单个站点重新执行 首页 → 分类 → 详情 → 搜索 抓取，获取完整请求日志 */
    private fun startSiteTrace(site: SiteCheckResult) {
        if (checkingUrl != null) {
            toast("正在体检，请稍候")
            return
        }
        val apiUrl = reportUrl
        if (apiUrl.isNullOrBlank()) {
            toast("未找到当前配置")
            return
        }
        if (site.key.isBlank()) {
            toast("缺少站点 key，无法抓取")
            return
        }
        if (site.type != 3) {
            toast("仅 Spider 站点支持抓取完整请求日志")
            return
        }
        checkingUrl = apiUrl
        capturingSiteKey = site.key
        checkProgressDone = 0
        checkProgressTotal = 0
        checkProgressText = "抓取 ${site.name.ifBlank { site.key }} 的首页/分类/详情/搜索请求…"
        Thread {
            var failMessage = ""
            val result = try {
                ConfigHealthChecker.traceSite(apiUrl, site.key) { text ->
                    handler.post { checkProgressText = text }
                }
            } catch (th: Throwable) {
                failMessage = th.message ?: th.javaClass.simpleName
                null
            }
            handler.post {
                checkingUrl = null
                capturingSiteKey = null
                if (result != null) {
                    ConfigHealthChecker.updateSiteResult(apiUrl, result)
                    detailSite = result
                    healthVersion++
                    toast("请求日志抓取完成：${result.trace.size} 条请求")
                } else {
                    toast("抓取失败：${failMessage.ifEmpty { "未找到站点 ${site.key}" }}")
                }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun deleteItem(item: String) {
        menuItem = null
        val isVod = tab == TAB_VOD
        val historyKey = if (isVod) HawkConfig.API_HISTORY else HawkConfig.LIVE_API_HISTORY
        val history = Hawk.get(historyKey, ArrayList<String>())
        history.remove(item)
        Hawk.put(historyKey, history)

        val current = if (isVod) Hawk.get(HawkConfig.API_URL, "") else Hawk.get(HawkConfig.LIVE_API_URL, "")
        if (current == item) {
            val next = history.firstOrNull { it.isNotBlank() }.orEmpty()
            if (isVod) applyVodUrl(next) else applyLiveUrl(next)
            if (next.isEmpty()) toast("当前 URL 已清空")
        } else {
            loadData()
        }
    }

    private fun openAddDialog() {
        addText = ""
        addVisible = true
    }

    private fun confirmAdd() {
        val url = normalizeUrl(addText)
        if (url == null) {
            toast("请输入正确的配置地址")
            return
        }
        if (tab == TAB_VOD) {
            HistoryHelper.setApiHistory(url)
            addVisible = false
            applyVodUrl(url)
        } else {
            HistoryHelper.setLiveApiHistory(url)
            addVisible = false
            applyLiveUrl(url)
        }
    }

    private fun normalizeUrl(input: String): String? {
        val value = input.trim()
        if (value.isEmpty()) return null
        if (!value.contains("://")) return null
        return value
    }

    private fun pickLocalConfig() {
        if (!XXPermissions.isGranted(this, Permission.Group.STORAGE)) {
            toast("请选择文件前需要先授予存储权限")
            XXPermissions.with(this)
                .permission(Permission.Group.STORAGE)
                .request(object : OnPermissionCallback {
                    override fun onGranted(permissions: MutableList<String>, all: Boolean) {
                        if (all) startLocalFilePicker()
                    }

                    override fun onDenied(permissions: MutableList<String>, never: Boolean) {
                        if (never) {
                            toast("获取存储权限失败,请在系统设置中开启")
                            XXPermissions.startPermissionActivity(this@ConfigManagerActivity, permissions)
                        } else {
                            toast("获取存储权限失败")
                        }
                    }
                })
            return
        }
        startLocalFilePicker()
    }

    private fun startLocalFilePicker() {
        val intent = Intent(this, LocalFileActivity::class.java)
        intent.putExtra(LocalFileActivity.EXTRA_LIVE, false)
        startActivityForResult(intent, REQUEST_LOCAL_CONFIG)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_LOCAL_CONFIG || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val localApi = localConfigToApi(uri)
        if (localApi.isEmpty()) {
            toast("读取本地配置失败")
            return
        }
        addText = localApi
    }

    private fun localConfigToApi(uri: Uri): String {
        var path = getPathFromUri(uri)
        if (path.isNullOrEmpty()) {
            path = copyUriToLocalConfig(uri)
        }
        if (path.isNullOrEmpty()) return ""
        val storageRoot = Environment.getExternalStorageDirectory().absolutePath
        if (path.startsWith(storageRoot)) {
            return "clan://localhost/" + path.substring(storageRoot.length).trimStart('/')
        }
        path = copyUriToLocalConfig(uri)
        if (path.isNotEmpty() && path.startsWith(storageRoot)) {
            return "clan://localhost/" + path.substring(storageRoot.length).trimStart('/')
        }
        return ""
    }

    private fun getPathFromUri(uri: Uri): String? {
        try {
            if ("file".equals(uri.scheme, true)) return uri.path
            if (DocumentsContract.isDocumentUri(this, uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                if ("com.android.externalstorage.documents" == uri.authority) {
                    val split = docId.split(":")
                    if (split.size > 1 && "primary".equals(split[0], true)) {
                        return "${Environment.getExternalStorageDirectory().absolutePath}/${split[1]}"
                    }
                }
                if ("com.android.providers.downloads.documents" == uri.authority && docId.startsWith("raw:")) {
                    return docId.substring(4)
                }
            }
        } catch (ignored: Throwable) {
        }
        return null
    }

    private fun copyUriToLocalConfig(uri: Uri): String {
        var input: InputStream? = null
        var output: FileOutputStream? = null
        try {
            input = contentResolver.openInputStream(uri) ?: return ""
            val dir = File(FileUtils.getExternalCachePath(), "config")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, getDisplayName(uri))
            output = FileOutputStream(file)
            val buffer = ByteArray(8192)
            while (true) {
                val length = input.read(buffer)
                if (length == -1) break
                output.write(buffer, 0, length)
            }
            return file.absolutePath
        } catch (th: Throwable) {
            th.printStackTrace()
            return ""
        } finally {
            try {
                output?.close()
            } catch (ignored: Throwable) {
            }
            try {
                input?.close()
            } catch (ignored: Throwable) {
            }
        }
    }

    private fun getDisplayName(uri: Uri): String {
        var name = "local_config.json"
        var cursor: Cursor? = null
        try {
            cursor = contentResolver.query(uri, null, null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val displayName = cursor.getString(index)
                    if (!displayName.isNullOrEmpty()) name = displayName
                }
            }
        } catch (ignored: Throwable) {
        } finally {
            cursor?.close()
        }
        return name
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    // ===== 健康检查 / 订阅更新 =====

    private fun refreshHealthState() {
        autoHours = ConfigUpdateManager.autoUpdateHours()
        pendingUpdates = ConfigUpdateManager.pendingAll().associateBy { it.apiUrl }
        healthVersion++
    }

    /** 一键测速：并发拉取当前列表的全部配置地址，只测配置本身可用性与耗时 */
    private fun runSpeedTestAll() {
        if (checkingUrl != null) {
            toast("正在体检，请稍候")
            return
        }
        val list = (if (tab == TAB_VOD) vodList else liveList).filter { it.isNotBlank() }
        if (list.isEmpty()) {
            toast("当前列表没有可测速的配置")
            return
        }
        checkingUrl = "all"
        checkProgressDone = 0
        checkProgressTotal = list.size
        checkProgressText = "准备测速 ${list.size} 个配置…"
        Thread {
            val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
            val futures = ArrayList<java.util.concurrent.Future<*>>()
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            for (url in list) {
                futures.add(pool.submit(java.util.concurrent.Callable {
                    try {
                        ConfigHealthChecker.checkReachability(url)
                    } catch (_: Throwable) {
                    }
                    val current = done.incrementAndGet()
                    handler.post {
                        checkProgressDone = current
                        checkProgressText = "已测速 $current/${list.size}"
                    }
                }))
            }
            for (future in futures) {
                try {
                    future.get()
                } catch (_: Throwable) {
                }
            }
            pool.shutdownNow()
            handler.post {
                checkingUrl = null
                healthVersion++
                toast("测速完成：共 ${list.size} 个配置")
            }
        }.apply { isDaemon = true }.start()
    }

    /** 站点体检：quick=false 为快速（首页/JAR），true 为深度（搜索接口 + 执行 Spider） */
    private fun runSiteCheck(apiUrl: String, deep: Boolean) {
        if (checkingUrl != null) {
            toast("正在体检，请稍候")
            return
        }
        if (apiUrl.isBlank()) {
            toast("当前没有可体检的配置")
            return
        }
        checkingUrl = apiUrl
        checkProgressDone = 0
        checkProgressTotal = 0
        checkProgressText = if (deep) "深度体检准备中…" else "站点体检准备中…"
        Thread {
            val result = try {
                ConfigHealthChecker.checkConfig(apiUrl, deep) { done, total, text ->
                    handler.post {
                        checkProgressDone = done
                        checkProgressTotal = total
                        checkProgressText = text
                    }
                }
            } catch (th: Throwable) {
                ConfigHealthChecker.recordFailure(apiUrl, "体检异常: ${th.message ?: th.javaClass.simpleName}")
            }
            handler.post {
                checkingUrl = null
                healthVersion++
                reportUrl = apiUrl
                detailSite = null
                toast(
                    if (result.ok) {
                        if (deep) "深度体检完成" else "站点体检完成"
                    } else {
                        "体检发现问题：${result.error.ifEmpty { "部分站点不可用" }}"
                    }
                )
            }
        }.apply { isDaemon = true }.start()
    }

    private fun cycleAutoHours() {
        val options = listOf(0, 1, 3, 6, 12, 24)
        var index = options.indexOf(ConfigUpdateManager.autoUpdateHours())
        if (index < 0) index = 0
        val next = options[(index + 1) % options.size]
        ConfigUpdateManager.setAutoUpdateHours(next)
        refreshHealthState()
        toast(if (next == 0) "已关闭配置自动更新" else "启动时检查，并每 $next 小时自动更新当前源")
    }

    private fun checkUpdatesManually() {
        if (checkingUrl != null) {
            toast("正在体检，请稍候")
            return
        }
        toast("正在检查配置更新…")
        ConfigUpdateManager.checkNow {
            refreshHealthState()
            val pending = ConfigUpdateManager.pendingAll()
            if (pending.isEmpty()) {
                toast("所有配置均为最新")
            } else {
                toast("发现 ${pending.size} 个配置有更新，返回首页会自动应用当前源")
            }
        }
    }

    private fun applyPendingUpdate(apiUrl: String) {
        if (apiUrl.isBlank()) return
        toast("正在应用更新…")
        ConfigUpdateManager.applyUpdate(apiUrl) { ok, message ->
            refreshHealthState()
            if (!ok) {
                toast(message)
                return@applyUpdate
            }
            val currentVodUrl: String = Hawk.get(HawkConfig.API_URL, "")
            val currentLiveUrl: String = Hawk.get(HawkConfig.LIVE_API_URL, "")
            if (apiUrl == currentVodUrl || apiUrl == currentLiveUrl) {
                toast(message)
                reportUrl = null
                scheduleReload()
            } else {
                toast("$message（下次切换该配置时生效）")
            }
        }
    }

    private fun ignorePendingUpdate(apiUrl: String) {
        ConfigUpdateManager.ignorePending(apiUrl)
        refreshHealthState()
        toast("已忽略本次更新")
    }

    // ===== UI =====

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun Content() {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Header(onBack = { finish() }, onAdd = { openAddDialog() })
                TabBar()
                val list = if (tab == TAB_VOD) vodList else liveList
                val tabUrl = if (tab == TAB_VOD) currentVod else currentLive
                HealthToolbar(
                    autoHours = autoHours,
                    checking = checkingUrl != null,
                    pendingCount = pendingUpdates.size,
                    onSpeedTestAll = { runSpeedTestAll() },
                    onCurrentCheck = {
                        val url = if (tab == TAB_VOD) currentVod else if (currentLive.isNotEmpty()) currentLive else currentVod
                        runSiteCheck(url, false)
                    },
                    onCheckUpdates = { checkUpdatesManually() },
                    onCycleAutoHours = { cycleAutoHours() }
                )
                val checking = checkingUrl
                if (checking != null) {
                    CheckProgressBar(
                        done = checkProgressDone,
                        total = checkProgressTotal,
                        text = checkProgressText
                    )
                }
                val pendingForTab = pendingUpdates[tabUrl] ?: run {
                    var found: PendingUpdate? = null
                    for (url in list) {
                        val item = pendingUpdates[url]
                        if (item != null) {
                            found = item
                            break
                        }
                    }
                    found
                }
                if (pendingForTab != null) {
                    UpdateBanner(
                        pending = pendingForTab,
                        onApply = { applyPendingUpdate(pendingForTab.apiUrl) },
                        onIgnore = { ignorePendingUpdate(pendingForTab.apiUrl) }
                    )
                }
                if (tab == TAB_VOD && list.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "当前 URL 已清空",
                            color = BlinkColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (tab == TAB_LIVE) {
                            item(key = "follow_vod") {
                                ConfigRow(
                                    item = currentVod,
                                    isCurrent = currentLive.isEmpty(),
                                    isVod = false,
                                    menuVisible = false,
                                    onClick = { switchToFollowVod() },
                                    onLongClick = {},
                                    onSwitchChange = { checked ->
                                        if (checked) {
                                            switchToFollowVod()
                                        } else {
                                            toast("当前使用中的配置不可关闭")
                                        }
                                    },
                                    onMenuClick = {},
                                    onDismissMenu = {},
                                    onCopy = {},
                                    onDelete = {},
                                    titleOverride = "跟随点播源",
                                    subtitleOverride = when {
                                        currentVod.isEmpty() -> "点播配置为空，请先添加点播源"
                                        currentLive.isEmpty() -> "当前使用 · 点播配置内置的直播源"
                                        else -> "使用点播配置内置的直播源"
                                    },
                                    showMenu = false
                                )
                            }
                        }
                        items(count = list.size) { index ->
                            val item = list[index]
                            val record = remember(healthVersion, item) { ConfigHealthStore.snapshot(item) }
                            val pendingItem = pendingUpdates[item]
                            ConfigRow(
                                item = item,
                                isCurrent = item == tabUrl,
                                isVod = tab == TAB_VOD,
                                menuVisible = menuItem == item,
                                onClick = { switchTo(item) },
                                onLongClick = { menuItem = item },
                                onSwitchChange = { checked ->
                                    if (checked) {
                                        switchTo(item)
                                    } else {
                                        toast("当前使用中的配置不可关闭")
                                    }
                                },
                                onMenuClick = { menuItem = item },
                                onDismissMenu = { if (menuItem == item) menuItem = null },
                                onCopy = { copyItem(item) },
                                onDelete = { deleteItem(item) },
                                healthRecord = record,
                                pendingUpdate = pendingItem,
                                checkingThis = checkingUrl == item,
                                onSiteCheck = {
                                    menuItem = null
                                    runSiteCheck(item, false)
                                },
                                onDeepCheck = {
                                    menuItem = null
                                    runSiteCheck(item, true)
                                },
                                onOpenReport = {
                                    menuItem = null
                                    reportUrl = item
                                    detailSite = null
                                },
                                onApplyUpdate = {
                                    menuItem = null
                                    applyPendingUpdate(item)
                                },
                                onIgnoreUpdate = {
                                    menuItem = null
                                    ignorePendingUpdate(item)
                                }
                            )
                        }
                    }
                }
            }
            if (addVisible) AddDialog()
            val currentReportUrl = reportUrl
            if (currentReportUrl != null) {
                HealthReportOverlay(
                    apiUrl = currentReportUrl,
                    result = remember(healthVersion, currentReportUrl) { ConfigHealthChecker.lastResult(currentReportUrl) },
                    snapshot = remember(healthVersion, currentReportUrl) { ConfigHealthStore.snapshot(currentReportUrl) },
                    checking = checkingUrl != null,
                    checkingText = checkProgressText,
                    onBack = {
                        detailSite = null
                        reportUrl = null
                    },
                    onRecheckQuick = { runSiteCheck(currentReportUrl, false) },
                    onRecheckDeep = { runSiteCheck(currentReportUrl, true) },
                    detailSite = detailSite,
                    onSiteClick = { site -> detailSite = site },
                    onSiteBack = { detailSite = null }
                )
            }
            if (javaDialogVisible) JavaCodeDialog()
        }
    }

    @Composable
    private fun JavaCodeDialog() {
        AlertDialog(
            onDismissRequest = { javaDialogVisible = false },
            title = {
                Text(
                    text = "Java Spider 骨架",
                    fontSize = 15.sp,
                    color = BlinkColors.TextPrimary
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = javaDialogCode,
                        color = BlinkColors.TextSecondary,
                        fontSize = 9.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { copyText(javaDialogCode, "已复制 Java 代码") }) {
                    Text("复制 Java", fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { javaDialogVisible = false }) {
                    Text("关闭", fontSize = 13.sp)
                }
            },
            containerColor = BlinkColors.Overlay
        )
    }

    @Composable
    private fun Header(onBack: () -> Unit, onAdd: () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_back),
                    contentDescription = "返回",
                    tint = BlinkColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = "配置管理",
                color = BlinkColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = onAdd) {
                Text(text = "+", color = BlinkColors.TextPrimary, fontSize = 24.sp)
            }
        }
    }

    @Composable
    private fun TabBar() {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp)
        ) {
            TabItem("点播", tab == TAB_VOD, Modifier.weight(1f)) { tab = TAB_VOD }
            TabItem("直播", tab == TAB_LIVE, Modifier.weight(1f)) { tab = TAB_LIVE }
        }
    }

    @Composable
    private fun TabItem(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
        Column(
            modifier = modifier
                .clickable { onClick() }
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                color = if (selected) BlinkColors.TextPrimary else BlinkColors.TextTertiary,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(2.dp)
                    .background(if (selected) BlinkColors.Brand else Color.Transparent)
            )
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ConfigRow(
        item: String,
        isCurrent: Boolean,
        isVod: Boolean,
        menuVisible: Boolean,
        onClick: () -> Unit,
        onLongClick: () -> Unit,
        onSwitchChange: (Boolean) -> Unit,
        onMenuClick: () -> Unit,
        onDismissMenu: () -> Unit,
        onCopy: () -> Unit,
        onDelete: () -> Unit,
        titleOverride: String? = null,
        subtitleOverride: String? = null,
        showMenu: Boolean = true,
        healthRecord: ConfigHealthSnapshot? = null,
        pendingUpdate: PendingUpdate? = null,
        checkingThis: Boolean = false,
        onSiteCheck: (() -> Unit)? = null,
        onDeepCheck: (() -> Unit)? = null,
        onOpenReport: (() -> Unit)? = null,
        onApplyUpdate: (() -> Unit)? = null,
        onIgnoreUpdate: (() -> Unit)? = null
    ) {
        val dead = healthRecord != null && !healthRecord.ok
        val bgColor = if (dead) BlinkColors.Card.copy(alpha = 0.42f) else BlinkColors.Card
        val titleColor = if (dead) BlinkColors.TextTertiary else BlinkColors.TextPrimary
        val iconTint = if (dead) BlinkColors.TextTertiary else BlinkColors.TextPrimary
        val subtitleText = if (subtitleOverride != null) {
            subtitleOverride
        } else {
            buildString {
                append(if (isCurrent) "当前使用" else if (isVod) "点播源" else "直播源")
                if (checkingThis) {
                    append(" · 体检中…")
                } else if (healthRecord != null) {
                    append(" · ")
                    append(if (healthRecord.ok) "✓ " else "✗ ")
                    append(healthRecord.summary)
                    if (healthRecord.checkedAt > 0) {
                        append(" · ").append(formatClock(healthRecord.checkedAt))
                    }
                }
                if (pendingUpdate != null) append(" · 有新源")
            }
        }
        val subtitleColor = when {
            dead -> BlinkColors.Error.copy(alpha = 0.85f)
            subtitleOverride == null && (isCurrent || pendingUpdate != null) -> BlinkColors.Brand
            else -> BlinkColors.TextSecondary
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgColor, RoundedCornerShape(8.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = if (isVod) R.drawable.icon_video else R.drawable.icon_live),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = titleOverride ?: if (HistoryHelper.isApiLineSource(item)) "[仓] $item" else item,
                        color = titleColor,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (dead) BadgeTag("失效", BlinkColors.Error)
                    if (pendingUpdate != null) {
                        BadgeTag(if (pendingUpdate.addedCount > 0) "有新源" else "有更新", BlinkColors.Brand)
                    }
                    if (checkingThis) BadgeTag("体检中", BlinkColors.Brand)
                }
                Text(
                    text = subtitleText,
                    color = subtitleColor,
                    fontSize = 10.sp,
                    maxLines = if (subtitleOverride == null && healthRecord != null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (showMenu) {
                Box {
                    Text(
                        text = "⋯",
                        color = BlinkColors.TextSecondary,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .clickable { onMenuClick() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    DropdownMenu(expanded = menuVisible, onDismissRequest = onDismissMenu) {
                        DropdownMenuItem(text = { Text("复制", fontSize = 13.sp) }, onClick = onCopy)
                        if (onSiteCheck != null) {
                            DropdownMenuItem(
                                text = { Text("站点体检（快速）", fontSize = 13.sp) },
                                onClick = onSiteCheck
                            )
                        }
                        if (onDeepCheck != null) {
                            DropdownMenuItem(
                                text = { Text("深度体检（搜索 + Spider）", fontSize = 13.sp) },
                                onClick = onDeepCheck
                            )
                        }
                        if (onOpenReport != null && healthRecord != null) {
                            DropdownMenuItem(
                                text = { Text("查看体检报告", fontSize = 13.sp) },
                                onClick = onOpenReport
                            )
                        }
                        if (pendingUpdate != null && onApplyUpdate != null) {
                            DropdownMenuItem(
                                text = { Text("应用更新：${pendingUpdate.describe()}", fontSize = 13.sp) },
                                onClick = onApplyUpdate
                            )
                        }
                        if (pendingUpdate != null && onIgnoreUpdate != null) {
                            DropdownMenuItem(
                                text = { Text("忽略更新", fontSize = 13.sp) },
                                onClick = onIgnoreUpdate
                            )
                        }
                        DropdownMenuItem(text = { Text("删除", fontSize = 13.sp) }, onClick = onDelete)
                    }
                }
            }
            Switch(checked = isCurrent, onCheckedChange = onSwitchChange)
        }
    }

    @Composable
    private fun AddDialog() {
        val isVod = tab == TAB_VOD
        AlertDialog(
            onDismissRequest = { addVisible = false },
            title = {
                Text(
                    text = if (isVod) "添加点播源" else "添加直播源",
                    fontSize = 15.sp,
                    color = BlinkColors.TextPrimary
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = addText,
                        onValueChange = { addText = it },
                        singleLine = true,
                        placeholder = { Text(if (isVod) "请输入点播配置地址" else "请输入直播配置地址", fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isVod) {
                        Text(
                            text = "从本地文件选择",
                            color = BlinkColors.Brand,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .clickable { pickLocalConfig() }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmAdd() }) { Text("确定", fontSize = 13.sp) }
            },
            dismissButton = {
                TextButton(onClick = { addVisible = false }) { Text("取消", fontSize = 13.sp) }
            },
            containerColor = BlinkColors.Overlay
        )
    }

    // ===== 健康检查 / 更新 UI =====

    private fun formatClock(ts: Long): String {
        if (ts <= 0) return ""
        return java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts))
    }

    private fun siteTypeLabel(type: Int): String = when (type) {
        0 -> "XML 接口"
        1 -> "JSON 接口"
        3 -> "Spider 爬虫"
        4 -> "JSON 爬虫扩展"
        else -> "未知类型"
    }

    private fun snapshotSiteToResult(site: SiteHealthSnapshot): SiteCheckResult {
        val lines = ArrayList<String>()
        lines.add("key: ${site.key}")
        lines.add("name: ${site.name}")
        lines.add("type: ${site.type} (${siteTypeLabel(site.type)})")
        lines.add("protocol: ${site.protocol}")
        lines.add("api: ${site.api}")
        lines.add("站点地址: ${site.primaryUrl.ifEmpty { "（Spider 内部请求，需重新深度体检抓取）" }}")
        lines.add("状态: HTTP ${site.status} · 耗时 ${site.latencyMs}ms")
        if (site.error.isNotEmpty()) lines.add("错误: ${site.error}")
        return SiteCheckResult(
            key = site.key,
            name = site.name,
            type = site.type,
            protocol = site.protocol,
            api = site.api,
            primaryUrl = site.primaryUrl,
            ok = site.ok,
            latencyMs = site.latencyMs,
            httpStatus = site.status,
            error = site.error,
            detailLines = lines
        )
    }

    @Composable
    private fun HealthToolbar(
        autoHours: Int,
        checking: Boolean,
        pendingCount: Int,
        onSpeedTestAll: () -> Unit,
        onCurrentCheck: () -> Unit,
        onCheckUpdates: () -> Unit,
        onCycleAutoHours: () -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolButton("测速全部", enabled = !checking, onClick = onSpeedTestAll)
                ToolButton("当前体检", enabled = !checking, onClick = onCurrentCheck)
                ToolButton("检查更新", enabled = !checking, onClick = onCheckUpdates)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (autoHours <= 0) {
                        "订阅自动更新：已关闭（点击切换）"
                    } else {
                        "订阅自动更新：启动时检查 + 每 $autoHours 小时（点击切换）"
                    },
                    color = BlinkColors.TextTertiary,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clickable { onCycleAutoHours() }
                        .padding(vertical = 2.dp)
                )
                Spacer(modifier = Modifier.weight(1f))
                if (pendingCount > 0) {
                    Text(
                        text = "$pendingCount 个配置有新源",
                        color = BlinkColors.Brand,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }

    @Composable
    private fun ToolButton(text: String, enabled: Boolean, onClick: () -> Unit) {
        Text(
            text = text,
            color = if (enabled) BlinkColors.Brand else BlinkColors.TextTertiary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .background(
                    BlinkColors.Brand.copy(alpha = if (enabled) 0.12f else 0.05f),
                    RoundedCornerShape(8.dp)
                )
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }

    @Composable
    private fun CheckProgressBar(done: Int, total: Int, text: String) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (total > 0) "正在检测 $done/$total · $text" else text,
                color = BlinkColors.Brand,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = BlinkColors.Brand,
                trackColor = BlinkColors.GhostFill
            )
        }
    }

    @Composable
    private fun UpdateBanner(pending: PendingUpdate, onApply: () -> Unit, onIgnore: () -> Unit) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .background(BlinkColors.Brand.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = "发现配置更新：${pending.describe()}",
                color = BlinkColors.Brand,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            if (pending.addedNames.isNotEmpty()) {
                Text(
                    text = "新增源：" + pending.addedNames.take(6).joinToString("、") +
                        if (pending.addedNames.size > 6) "…" else "",
                    color = BlinkColors.TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Text(
                text = pending.apiUrl,
                color = BlinkColors.TextTertiary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolButton("立即更新", enabled = true, onClick = onApply)
                Text(
                    text = "忽略",
                    color = BlinkColors.TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clickable(onClick = onIgnore)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }

    @Composable
    private fun BadgeTag(text: String, color: Color) {
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .padding(start = 4.dp)
                .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }

    @Composable
    private fun HealthReportOverlay(
        apiUrl: String,
        result: ConfigCheckResult?,
        snapshot: ConfigHealthSnapshot?,
        checking: Boolean,
        checkingText: String,
        onBack: () -> Unit,
        onRecheckQuick: () -> Unit,
        onRecheckDeep: () -> Unit,
        detailSite: SiteCheckResult?,
        onSiteClick: (SiteCheckResult) -> Unit,
        onSiteBack: () -> Unit
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BlinkColors.Background)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { if (detailSite != null) onSiteBack() else onBack() }) {
                        Icon(
                            painter = painterResource(id = R.drawable.icon_back),
                            contentDescription = "返回",
                            tint = BlinkColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (detailSite != null) {
                                detailSite.name.ifBlank { detailSite.key }
                            } else {
                                "体检报告"
                            },
                            color = BlinkColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (detailSite != null) {
                                detailSite.protocol.ifEmpty { siteTypeLabel(detailSite.type) }
                            } else {
                                apiUrl
                            },
                            color = BlinkColors.TextTertiary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (detailSite == null) {
                        ToolButton("快速体检", enabled = !checking, onClick = onRecheckQuick)
                        Spacer(modifier = Modifier.width(4.dp))
                        ToolButton("深度体检", enabled = !checking, onClick = onRecheckDeep)
                    }
                }
                if (checking) {
                    CheckProgressBar(done = 0, total = 0, text = checkingText)
                }
                val currentDetail = detailSite
                if (currentDetail != null) {
                    SiteDetailContent(
                        site = currentDetail,
                        capturing = capturingSiteKey == currentDetail.key,
                        onCaptureTrace = { startSiteTrace(currentDetail) },
                        onCopyLog = { copySiteLog(currentDetail) },
                        onShowJava = { showJavaForSite(currentDetail) }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val current = result
                        if (current != null) {
                            item(key = "summary") {
                                ReportCard(title = "配置概览", lines = current.summaryLines)
                            }
                            if (current.configTrace.isNotEmpty()) {
                                item(key = "config_trace") {
                                    ReportTraceCard(title = "配置请求记录", traces = current.configTrace)
                                }
                            }
                            if (current.sites.isNotEmpty()) {
                                item(key = "sites_header") {
                                    SectionLabel("站点检测：${current.sitesOk}/${current.sites.size} 可用（点开查看全部字段与请求 URL）")
                                }
                                items(current.sites) { site ->
                                    SiteRow(site = site, onClick = { onSiteClick(site) })
                                }
                            } else if (current.sitesTotal > 0) {
                                item(key = "sites_pending") {
                                    HintText("尚未逐站点体检，点击右上角「快速体检」或「深度体检」测试全部 ${current.sitesTotal} 个站点")
                                }
                            }
                            if (current.liveDetails.isNotEmpty()) {
                                item(key = "live_header") {
                                    SectionLabel("直播线路：${current.liveDetails.count { it.ok }}/${current.liveDetails.size} 组可用")
                                }
                                items(current.liveDetails) { live ->
                                    LiveRow(live)
                                }
                            }
                        } else if (snapshot != null) {
                            item(key = "snapshot") {
                                ReportCard(
                                    title = "上次体检摘要",
                                    lines = listOf(
                                        "结果: ${if (snapshot.ok) "正常" else "异常"} · ${snapshot.summary}",
                                        "检查时间: ${formatClock(snapshot.checkedAt)}",
                                        "格式: ${snapshot.format.ifEmpty { "-" }}"
                                    )
                                )
                            }
                            if (snapshot.sites.isNotEmpty()) {
                                item(key = "snapshot_sites_header") {
                                    SectionLabel("站点状态（仅保留摘要，重新体检可查看全部字段与请求 URL）")
                                }
                                items(snapshot.sites) { site ->
                                    val pseudo = snapshotSiteToResult(site)
                                    SiteRow(site = pseudo, onClick = { onSiteClick(pseudo) })
                                }
                            }
                        } else {
                            item(key = "empty") {
                                HintText("暂无体检记录，点击右上角「快速体检」开始检测")
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ReportCard(title: String, lines: List<String>) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BlinkColors.Card, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            lines.forEach { line ->
                Text(
                    text = line,
                    color = BlinkColors.TextSecondary,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }

    @Composable
    private fun ReportTraceCard(
        title: String,
        traces: List<RequestTrace>,
        onCopyCurl: ((RequestTrace) -> Unit)? = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BlinkColors.Card, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = title,
                color = BlinkColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            traces.forEachIndexed { index, trace ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(1.dp)
                            .background(BlinkColors.Stroke)
                    )
                }
                TraceLine(trace, onCopyCurl)
            }
        }
    }

    @Composable
    private fun TraceLine(trace: RequestTrace, onCopyCurl: ((RequestTrace) -> Unit)? = null) {
        var expanded by remember(trace) { mutableStateOf(true) }
        val hasDetails = trace.query.isNotEmpty() || trace.headers.isNotEmpty() ||
            trace.requestBody.isNotEmpty() || trace.responsePreview.isNotEmpty()
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (trace.ok) "✓" else "✗",
                    color = if (trace.ok) BlinkColors.Brand else BlinkColors.Error,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${trace.method} · ${trace.label}" + if (trace.stage.isNotEmpty()) " · ${trace.stage}" else "",
                    color = BlinkColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val meta = buildString {
                    if (trace.status > 0) append("HTTP ${trace.status} · ")
                    append("${trace.elapsedMs}ms")
                    if (trace.bytes > 0) append(" · ${ConfigHealthChecker.formatBytes(trace.bytes)}")
                }
                Text(meta, color = BlinkColors.TextSecondary, fontSize = 10.sp)
            }
            if (trace.url.isNotEmpty()) {
                Text(
                    text = trace.url,
                    color = BlinkColors.Brand.copy(alpha = 0.9f),
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (onCopyCurl != null && trace.url.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "复制 cURL",
                        color = BlinkColors.Brand,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .background(BlinkColors.Brand.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                            .clickable { onCopyCurl(trace) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    if (hasDetails) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (expanded) "收起请求/响应详情" else "展开请求/响应详情",
                            color = BlinkColors.TextTertiary,
                            fontSize = 9.sp,
                            modifier = Modifier
                                .clickable { expanded = !expanded }
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
            if (trace.error.isNotEmpty()) {
                Text(
                    text = "错误: ${trace.error}",
                    color = BlinkColors.Error,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            if (trace.note.isNotEmpty()) {
                Text(
                    text = trace.note,
                    color = BlinkColors.TextTertiary,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            if (expanded && hasDetails) {
                if (trace.query.isNotEmpty()) TraceDetailBlock("Query 参数", trace.query)
                if (trace.headers.isNotEmpty()) TraceDetailBlock("请求头", trace.headers)
                if (trace.requestBody.isNotEmpty()) TraceDetailBlock("请求体", trace.requestBody)
                if (trace.contentType.isNotEmpty()) {
                    Text(
                        text = "响应类型: ${trace.contentType}",
                        color = BlinkColors.TextSecondary,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (trace.responsePreview.isNotEmpty()) TraceDetailBlock("响应预览", trace.responsePreview)
            }
        }
    }

    @Composable
    private fun TraceDetailBlock(title: String, content: String) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .background(BlinkColors.GhostFill, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text(
                text = title,
                color = BlinkColors.TextSecondary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = content,
                color = BlinkColors.TextTertiary,
                fontSize = 9.sp
            )
        }
    }

    @Composable
    private fun SectionLabel(text: String) {
        Text(
            text = text,
            color = BlinkColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 4.dp)
        )
    }

    @Composable
    private fun HintText(text: String) {
        Text(
            text = text,
            color = BlinkColors.TextTertiary,
            fontSize = 11.sp,
            modifier = Modifier
                .fillMaxWidth()
                .background(BlinkColors.GhostFill, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }

    @Composable
    private fun SiteRow(site: SiteCheckResult, onClick: () -> Unit) {
        val hasWarning = site.ok && site.warnings.isNotEmpty()
        val dotColor = when {
            !site.ok -> BlinkColors.Error
            hasWarning -> BlinkColors.Warning
            else -> BlinkColors.Brand
        }
        val bg = if (site.ok) BlinkColors.Card else BlinkColors.Card.copy(alpha = 0.35f)
        val titleColor = if (site.ok) BlinkColors.TextPrimary else BlinkColors.TextTertiary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(10.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(dotColor, RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = site.name.ifBlank { site.key },
                    color = titleColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (site.ok) (if (hasWarning) "警告" else "可用") else "失效",
                    color = dotColor,
                    fontSize = 10.sp
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("${site.latencyMs}ms", color = BlinkColors.TextTertiary, fontSize = 10.sp)
            }
            Row(
                modifier = Modifier.padding(top = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${site.protocol.ifEmpty { siteTypeLabel(site.type) }} · key=${site.key}",
                    color = BlinkColors.TextTertiary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (site.httpStatus > 0) {
                    Text("HTTP ${site.httpStatus}", color = BlinkColors.TextTertiary, fontSize = 10.sp)
                }
            }
            if (site.primaryUrl.isNotEmpty()) {
                Text(
                    text = "站点地址: ${site.primaryUrl}",
                    color = BlinkColors.Brand.copy(alpha = if (site.ok) 0.9f else 0.55f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            } else if (site.api.isNotEmpty() && site.type == 3) {
                Text(
                    text = "接口: ${site.api}（深度体检抓取真实站点地址）",
                    color = BlinkColors.TextTertiary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (site.error.isNotEmpty()) {
                Text(
                    text = "错误: ${site.error}",
                    color = BlinkColors.Error.copy(alpha = 0.9f),
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (site.warnings.isNotEmpty()) {
                Text(
                    text = "提示: ${site.warnings.first()}" +
                        if (site.warnings.size > 1) " 等 ${site.warnings.size} 条" else "",
                    color = BlinkColors.Warning,
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }

    @Composable
    private fun LiveRow(live: LiveCheckResult) {
        val dotColor = if (live.ok) BlinkColors.Brand else BlinkColors.Error
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (live.ok) BlinkColors.Card else BlinkColors.Card.copy(alpha = 0.35f),
                    RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(dotColor, RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = live.name.ifBlank { "直播线路" },
                    color = if (live.ok) BlinkColors.TextPrimary else BlinkColors.TextTertiary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (live.channelCount > 0) {
                    Text("${live.channelCount} 频道", color = BlinkColors.TextSecondary, fontSize = 10.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(if (live.ok) "可用" else "失效", color = dotColor, fontSize = 10.sp)
                if (live.latencyMs > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("${live.latencyMs}ms", color = BlinkColors.TextTertiary, fontSize = 10.sp)
                }
            }
            if (live.url.isNotEmpty()) {
                Text(
                    text = "URL: ${live.url}",
                    color = BlinkColors.Brand.copy(alpha = if (live.ok) 0.9f else 0.55f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (live.epg.isNotEmpty()) {
                Text(
                    text = "EPG: ${live.epg}",
                    color = BlinkColors.TextTertiary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            if (live.error.isNotEmpty()) {
                Text(
                    text = "错误: ${live.error}",
                    color = BlinkColors.Error,
                    fontSize = 10.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (live.note.isNotEmpty()) {
                Text(
                    text = live.note,
                    color = BlinkColors.TextTertiary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            live.trace.forEach { trace -> TraceLine(trace) }
        }
    }

    @Composable
    private fun SiteDetailContent(
        site: SiteCheckResult,
        capturing: Boolean,
        onCaptureTrace: () -> Unit,
        onCopyLog: () -> Unit,
        onShowJava: () -> Unit
    ) {
        val statusColor = if (site.ok) BlinkColors.Brand else BlinkColors.Error
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (site.type == 3) {
                        ToolButton(
                            text = if (capturing) "抓取中…" else "抓取完整请求日志",
                            enabled = !capturing,
                            onClick = onCaptureTrace
                        )
                    }
                    ToolButton(
                        text = "复制日志",
                        enabled = site.trace.isNotEmpty() || site.detailLines.isNotEmpty(),
                        onClick = onCopyLog
                    )
                    ToolButton(text = "生成 Java", enabled = true, onClick = onShowJava)
                }
            }
            if (site.type == 3 && site.trace.none { it.label == "站点请求" }) {
                item(key = "trace_hint") {
                    HintText("点击「抓取完整请求日志」会依次执行 首页 → 分类 → 详情 → 搜索，并记录每条 HTTP 请求的 URL、Query 参数、请求头、请求体与响应预览；「生成 Java」会按抓包结果生成 Spider 骨架")
                }
            }
            item(key = "status") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BlinkColors.Card, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (site.ok) {
                            "检测结果: 可用" + if (site.warnings.isNotEmpty()) "（${site.warnings.size} 条警告）" else ""
                        } else {
                            "检测结果: 失效"
                        },
                        color = statusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val meta = buildString {
                        append("协议: ${site.protocol.ifEmpty { siteTypeLabel(site.type) }}")
                        append(" · 耗时: ${site.latencyMs}ms")
                        if (site.httpStatus > 0) append(" · HTTP ${site.httpStatus}")
                        if (site.bytes > 0) append(" · ${ConfigHealthChecker.formatBytes(site.bytes)}")
                        if (site.classCount > 0 || site.itemCount > 0) {
                            append(" · 分类 ${site.classCount} / 内容 ${site.itemCount}")
                        }
                        if (site.trace.isNotEmpty()) append(" · 请求 ${site.trace.size} 条")
                    }
                    Text(meta, color = BlinkColors.TextSecondary, fontSize = 10.sp)
                    if (site.primaryUrl.isNotEmpty()) {
                        Text(
                            text = "站点地址: ${site.primaryUrl}",
                            color = BlinkColors.Brand,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    } else if (site.api.isNotEmpty()) {
                        Text(
                            text = "站点地址: 由 Spider 脚本内部决定（接口: ${site.api}），点击「抓取完整请求日志」运行脚本并抓取其真实请求",
                            color = BlinkColors.TextSecondary,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                    if (site.error.isNotEmpty()) {
                        Text(
                            text = "错误: ${site.error}",
                            color = BlinkColors.Error,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                    site.warnings.forEach { warning ->
                        Text(
                            text = "警告: $warning",
                            color = BlinkColors.Warning,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
            item(key = "fields") {
                ReportCard(
                    title = "站点全部配置字段",
                    lines = if (site.detailLines.isEmpty()) {
                        listOf("（无字段信息，请重新体检获取完整字段）")
                    } else {
                        site.detailLines
                    }
                )
            }
            if (site.trace.isNotEmpty()) {
                item(key = "trace") {
                    ReportTraceCard(
                        title = "请求日志（${site.trace.size} 条）",
                        traces = site.trace,
                        onCopyCurl = { trace ->
                            val curl = RequestLogExporter.buildCurl(trace)
                            if (curl.isEmpty()) toast("该记录没有可复现的 URL") else copyText(curl, "已复制 cURL")
                        }
                    )
                }
            }
            if (site.stageOutputs.isNotEmpty()) {
                items(site.stageOutputs) { stage ->
                    ReportCard(
                        title = "Spider ${stage.label}返回预览" + if (stage.error.isNotEmpty()) "（失败）" else "",
                        lines = listOf(
                            "耗时: ${stage.elapsedMs}ms" + if (stage.error.isNotEmpty()) " · 错误: ${stage.error}" else "",
                            stage.output.ifEmpty { "（空）" }
                        )
                    )
                }
            } else if (site.spiderOutput.isNotEmpty()) {
                item(key = "spider_out") {
                    ReportCard(title = "Spider 首页返回预览", lines = listOf(site.spiderOutput))
                }
            }
        }
    }
}
