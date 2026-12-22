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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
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

    private val handler = Handler(Looper.getMainLooper())

    override fun init() {
        super.init()
        loadData()
    }

    override fun onResume() {
        super.onResume()
        loadData()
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

    // ===== UI =====

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun Content() {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Header(onBack = { finish() }, onAdd = { openAddDialog() })
                TabBar()
                val list = if (tab == TAB_VOD) vodList else liveList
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
                            ConfigRow(
                                item = item,
                                isCurrent = item == if (tab == TAB_VOD) currentVod else currentLive,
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
                                onDelete = { deleteItem(item) }
                            )
                        }
                    }
                }
            }
            if (addVisible) AddDialog()
        }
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
        showMenu: Boolean = true
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BlinkColors.Card, RoundedCornerShape(8.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = if (isVod) R.drawable.icon_video else R.drawable.icon_live),
                contentDescription = null,
                tint = BlinkColors.TextPrimary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = titleOverride ?: if (HistoryHelper.isApiLineSource(item)) "[仓] $item" else item,
                    color = BlinkColors.TextPrimary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleOverride ?: if (isCurrent) "当前使用" else if (isVod) "点播源" else "直播源",
                    color = if (isCurrent) BlinkColors.Brand else BlinkColors.TextSecondary,
                    fontSize = 10.sp,
                    maxLines = 1,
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
}
