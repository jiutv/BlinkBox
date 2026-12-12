package com.github.tvbox.osc.ui.activity

import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.recyclerview.widget.DiffUtil
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.api.DanmakuApi
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.IJKCode
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.adapter.ApiHistoryDialogAdapter
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter
import com.github.tvbox.osc.ui.dialog.AboutDialog
import com.github.tvbox.osc.ui.dialog.ApiDialog
import com.github.tvbox.osc.ui.dialog.ApiHistoryDialog
import com.github.tvbox.osc.ui.dialog.BackupDialog
import com.github.tvbox.osc.ui.dialog.DanmuApiDialog
import com.github.tvbox.osc.ui.dialog.SelectDialog
import com.github.tvbox.osc.ui.dialog.XWalkInitDialog
import com.github.tvbox.osc.util.AppManager
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.PlayerHelper
import com.github.tvbox.osc.viewmodel.SourceViewModel
import com.hjq.permissions.OnPermissionCallback
import com.hjq.permissions.Permission
import com.hjq.permissions.XXPermissions
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.FileCallback
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import tv.danmaku.ijk.media.player.IjkMediaPlayer
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * 设置页（Compose）：所有配置项与原有行为一致，弹窗沿用既有实现
 */
class SettingActivity : ComposeActivity() {

    private var debugVisible by mutableStateOf(false)
    private var debugOpen by mutableStateOf(false)
    private var api by mutableStateOf("")
    private var apiLineShown by mutableStateOf(false)
    private var apiLineName by mutableStateOf("")
    private var homeSiteName by mutableStateOf("")
    private var defaultLoadLive by mutableStateOf(false)
    private var homeRec by mutableStateOf(HawkConfig.DEFAULT_HOME_REC)
    private var homeRecStyle by mutableStateOf(false)
    private var searchView by mutableStateOf(0)
    private var fastSearch by mutableStateOf(true)
    private var playerType by mutableStateOf(2)
    private var ijkCodec by mutableStateOf("硬解码")
    private var m3u8Purify by mutableStateOf(false)
    private var danmuOpen by mutableStateOf(false)
    private var danmuApiText by mutableStateOf("")
    private var renderType by mutableStateOf(0)
    private var autoSwitchLine by mutableStateOf(true)
    private var dnsIndex by mutableStateOf(0)
    private var parseWebView by mutableStateOf(true)
    private var historyMerge by mutableStateOf(false)
    private var historyNum by mutableStateOf(0)
    private var scaleType by mutableStateOf(0)
    private var showPreview by mutableStateOf(true)
    private var ijkCachePlay by mutableStateOf(false)

    private val handler = Handler(Looper.getMainLooper())
    private var devPressCount = 0
    private val resetDevRunnable = Runnable { devPressCount = 0 }

    private var lastActionAt = 0L
    private var apiDialog: ApiDialog? = null
    private var selectLocalLive = false

    private var initialApi = ""
    private var initialHomeRec = HawkConfig.DEFAULT_HOME_REC
    private var initialLiveApi = ""

    private val intDiff = object : DiffUtil.ItemCallback<Int>() {
        override fun areItemsTheSame(oldItem: Int, newItem: Int): Boolean = oldItem == newItem

        override fun areContentsTheSame(oldItem: Int, newItem: Int): Boolean = oldItem == newItem
    }

    override fun init() {
        initialApi = Hawk.get(HawkConfig.API_URL, "")
        initialHomeRec = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
        initialLiveApi = Hawk.get(HawkConfig.LIVE_API_URL, "")
        loadStates()
        super.init()
    }

    private fun loadStates() {
        debugOpen = Hawk.get(HawkConfig.DEBUG_OPEN, false)
        api = Hawk.get(HawkConfig.API_URL, "")
        homeSiteName = ApiConfig.get().homeSourceBean.name
        defaultLoadLive = Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false)
        homeRec = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
        homeRecStyle = Hawk.get(HawkConfig.HOME_REC_STYLE, false)
        searchView = Hawk.get(HawkConfig.SEARCH_VIEW, 0)
        fastSearch = Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)
        playerType = Hawk.get(HawkConfig.PLAY_TYPE, 2)
        ijkCodec = Hawk.get(HawkConfig.IJK_CODEC, "硬解码")
        m3u8Purify = Hawk.get(HawkConfig.M3U8_PURIFY, false)
        danmuOpen = DanmuHelper.isOpen()
        refreshApiLine()
        refreshDanmuApiText()
        renderType = Hawk.get(HawkConfig.PLAY_RENDER, 0)
        autoSwitchLine = Hawk.get(HawkConfig.AUTO_SWITCH_LINE, true)
        dnsIndex = Hawk.get(HawkConfig.DOH_URL, 0)
        parseWebView = Hawk.get(HawkConfig.PARSE_WEBVIEW, true)
        historyMerge = Hawk.get(HawkConfig.HISTORY_MERGE, false)
        historyNum = Hawk.get(HawkConfig.HISTORY_NUM, 0)
        scaleType = Hawk.get(HawkConfig.PLAY_SCALE, 0)
        showPreview = Hawk.get(HawkConfig.SHOW_PREVIEW, true)
        ijkCachePlay = Hawk.get(HawkConfig.IJK_CACHE_PLAY, false)
    }

    @Composable
    override fun Content() {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (debugVisible) {
                item {
                    SettingCard {
                        SettingItem("调试模式", if (debugOpen) "已打开" else "已关闭") {
                            toggleDebug()
                        }
                    }
                }
            }
            item {
                SettingCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("配置地址", api, Modifier.weight(2f)) { showApiDialog() }
                        SettingItem("配置历史", "", Modifier.weight(1f)) { showApiHistoryDialog() }
                        if (apiLineShown) {
                            SettingItem("线路选择", apiLineName, Modifier.weight(1f)) { showApiLineDialog() }
                        }
                    }
                }
            }
            item {
                SettingCard {
                    SettingItem("首页站源", homeSiteName) { showHomeSiteDialog() }
                    SettingItem("下次进入", if (defaultLoadLive) "直播" else "点播") { toggleDefaultLoadLive() }
                }
            }
            item {
                SettingCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("首页推荐", getHomeRecName(homeRec), Modifier.weight(1f)) {
                            showHomeRecDialog()
                        }
                        SettingItem("首页多行", if (homeRecStyle) "是" else "否", Modifier.weight(1f)) {
                            toggleHomeRecStyle()
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("搜索展示", getSearchViewName(searchView), Modifier.weight(1f)) {
                            showSearchViewDialog()
                        }
                        SettingItem("聚合搜索", if (fastSearch) "开启" else "关闭", Modifier.weight(1f)) {
                            toggleFastSearch()
                        }
                    }
                }
            }
            item {
                SettingCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("播放器", PlayerHelper.getPlayerName(playerType), Modifier.weight(1f)) {
                            showPlayerDialog()
                        }
                        SettingItem("IJK解码方式", ijkCodec, Modifier.weight(1f)) { showIjkCodecDialog() }
                        SettingItem("去广告", if (m3u8Purify) "开启" else "关闭", Modifier.weight(1f)) {
                            toggleM3u8Purify()
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("弹幕", if (danmuOpen) "开启" else "关闭", Modifier.weight(1f)) {
                            toggleDanmu()
                        }
                        SettingItem("弹幕地址", danmuApiText, Modifier.weight(1f)) { showDanmuApiDialog() }
                    }
                }
            }
            item {
                SettingCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("渲染方式", PlayerHelper.getRenderName(renderType), Modifier.weight(1f)) {
                            showRenderDialog()
                        }
                        SettingItem("自动换线", if (autoSwitchLine) "开启" else "关闭", Modifier.weight(1f)) {
                            toggleAutoSwitchLine()
                        }
                        SettingItem(
                            "安全DNS",
                            OkGoHelper.dnsHttpsList.getOrElse(dnsIndex) { "" },
                            Modifier.weight(1f)
                        ) { showDnsDialog() }
                    }
                }
            }
            item {
                SettingCard {
                    SettingItem("嗅探Webview", if (parseWebView) "系统自带" else "XWalkView") {
                        toggleParseWebView()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("历史合并", if (historyMerge) "开启" else "关闭", Modifier.weight(1f)) {
                            toggleHistoryMerge()
                        }
                        SettingItem(
                            "历史记录",
                            HistoryHelper.getHistoryNumName(historyNum),
                            Modifier.weight(1f)
                        ) { showHistoryNumDialog() }
                    }
                }
            }
            item {
                SettingCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("换张壁纸", "", Modifier.weight(1f)) { downloadWallpaper() }
                        SettingItem("重置壁纸", "", Modifier.weight(1f)) { resetWallpaper() }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("画面缩放", PlayerHelper.getScaleName(scaleType), Modifier.weight(1f)) {
                            showScaleDialog()
                        }
                        SettingItem("窗口预览", if (showPreview) "开启" else "关闭", Modifier.weight(1f)) {
                            toggleShowPreview()
                        }
                    }
                }
            }
            item {
                SettingCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("IJK缓存", if (ijkCachePlay) "开启" else "关闭", Modifier.weight(1f)) {
                            toggleIjkCachePlay()
                        }
                        SettingItem("清空缓存", "", Modifier.weight(1f)) { clearCache() }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingItem("数据备份", "", Modifier.weight(1f)) { showBackupDialog() }
                        SettingItem("关于", "", Modifier.weight(1f)) { showAboutDialog() }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingCard(content: @Composable ColumnScope.() -> Unit) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = Color(0xCC353744)
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }

    @Composable
    private fun SettingItem(
        label: String,
        value: String,
        modifier: Modifier = Modifier,
        onClick: () -> Unit
    ) {
        Surface(
            modifier = modifier.height(52.dp),
            onClick = { guard(onClick) },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = label, color = Color.White, fontSize = 20.sp, maxLines = 1)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = value,
                    color = Color.White,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = ">",
                    color = Color.White,
                    fontSize = 24.sp,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }

    private fun guard(action: () -> Unit) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastActionAt < 500) return
        lastActionAt = now
        action()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun toggleDebug() {
        debugOpen = !Hawk.get(HawkConfig.DEBUG_OPEN, false)
        Hawk.put(HawkConfig.DEBUG_OPEN, debugOpen)
    }

    private fun toggleDefaultLoadLive() {
        defaultLoadLive = !Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false)
        Hawk.put(HawkConfig.DEFAULT_LOAD_LIVE, defaultLoadLive)
    }

    private fun toggleHomeRecStyle() {
        homeRecStyle = !Hawk.get(HawkConfig.HOME_REC_STYLE, false)
        Hawk.put(HawkConfig.HOME_REC_STYLE, homeRecStyle)
    }

    private fun toggleFastSearch() {
        fastSearch = !Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)
        Hawk.put(HawkConfig.FAST_SEARCH_MODE, fastSearch)
    }

    private fun toggleM3u8Purify() {
        m3u8Purify = !Hawk.get(HawkConfig.M3U8_PURIFY, false)
        Hawk.put(HawkConfig.M3U8_PURIFY, m3u8Purify)
    }

    private fun toggleDanmu() {
        val open = !DanmuHelper.isOpen()
        DanmuHelper.setOpen(open)
        danmuOpen = open
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, open))
    }

    private fun toggleAutoSwitchLine() {
        autoSwitchLine = !Hawk.get(HawkConfig.AUTO_SWITCH_LINE, true)
        Hawk.put(HawkConfig.AUTO_SWITCH_LINE, autoSwitchLine)
    }

    private fun toggleParseWebView() {
        val useSystem = !Hawk.get(HawkConfig.PARSE_WEBVIEW, true)
        Hawk.put(HawkConfig.PARSE_WEBVIEW, useSystem)
        parseWebView = useSystem
        if (!useSystem) {
            Toast.makeText(
                this,
                "注意: XWalkView只适用于部分低Android版本，Android5.0以上推荐使用系统自带",
                Toast.LENGTH_LONG
            ).show()
            XWalkInitDialog(this).show()
        }
    }

    private fun toggleHistoryMerge() {
        historyMerge = !Hawk.get(HawkConfig.HISTORY_MERGE, false)
        Hawk.put(HawkConfig.HISTORY_MERGE, historyMerge)
    }

    private fun toggleShowPreview() {
        showPreview = !Hawk.get(HawkConfig.SHOW_PREVIEW, true)
        Hawk.put(HawkConfig.SHOW_PREVIEW, showPreview)
    }

    private fun toggleIjkCachePlay() {
        ijkCachePlay = !Hawk.get(HawkConfig.IJK_CACHE_PLAY, false)
        Hawk.put(HawkConfig.IJK_CACHE_PLAY, ijkCachePlay)
    }

    private fun refreshApiLine() {
        val lines = Hawk.get(HawkConfig.API_LINE_LIST, ArrayList<String>())
        val current = Hawk.get(HawkConfig.API_URL, "")
        apiLineShown = HistoryHelper.isApiLineUrl(current)
        apiLineName = if (!apiLineShown) {
            ""
        } else {
            lines.firstOrNull { current == HistoryHelper.getApiLineUrl(it) }
                ?.let { HistoryHelper.getApiLineName(it) }
                .orEmpty()
        }
    }

    private fun refreshDanmuApiText() {
        danmuApiText = when {
            DanmakuApi.isUseDefault() -> "默认"
            Hawk.get(HawkConfig.DANMU_API, "").isNotEmpty() -> "自定义"
            else -> if (ApiConfig.get().danmaku.isEmpty()) "默认" else "接口"
        }
    }

    private fun showApiDialog() {
        val dialog = ApiDialog(this)
        apiDialog = dialog
        EventBus.getDefault().register(dialog)
        dialog.setOnListener(object : ApiDialog.OnListener {
            override fun onchange(newApi: String) {
                val oldApi = Hawk.get(HawkConfig.API_URL, "")
                Hawk.put(HawkConfig.API_URL, newApi)
                if (!HistoryHelper.isApiLineHistory(newApi)) {
                    HistoryHelper.clearApiLineList()
                }
                api = newApi
                refreshApiLine()
                if (oldApi != newApi) {
                    restartAppAfterConfigChanged()
                }
            }

            override fun onLocalConfig(live: Boolean) {
                openLocalConfig(live)
            }
        })
        dialog.setOnDismissListener {
            hideSysBar()
            EventBus.getDefault().unregister(it)
            apiDialog = null
        }
        dialog.show()
    }

    private fun showApiHistoryDialog() {
        val history = Hawk.get(HawkConfig.API_HISTORY, ArrayList<String>())
        if (history.isEmpty()) return
        val current = Hawk.get(HawkConfig.API_URL, "")
        val idx = if (history.contains(current)) history.indexOf(current) else 0
        val dialog = ApiHistoryDialog(this)
        dialog.setTip("历史配置列表")
        dialog.setAdapter(object : ApiHistoryDialogAdapter.SelectDialogInterface {
            override fun click(value: String) {
                val oldApi = Hawk.get(HawkConfig.API_URL, "")
                if (!HistoryHelper.isApiLineHistory(value)) {
                    HistoryHelper.clearApiLineList()
                }
                Hawk.put(HawkConfig.API_URL, value)
                Hawk.put(HawkConfig.LIVE_API_URL, value)
                HistoryHelper.setLiveApiHistory(value)
                api = value
                refreshApiLine()
                dialog.dismiss()
                if (oldApi != value) {
                    restartAppAfterConfigChanged()
                }
            }

            override fun del(value: String, data: ArrayList<String>) {
                Hawk.put(HawkConfig.API_HISTORY, data)
            }
        }, history, idx)
        dialog.show()
    }

    private fun showApiLineDialog() {
        val apiLines = Hawk.get(HawkConfig.API_LINE_LIST, ArrayList<String>())
        if (apiLines.isEmpty()) {
            toast("线路列表为空")
            return
        }
        val current = Hawk.get(HawkConfig.API_URL, "")
        var idx = 0
        for (i in apiLines.indices) {
            if (current == HistoryHelper.getApiLineUrl(apiLines[i])) {
                idx = i
                break
            }
        }
        val dialog = SelectDialog<String>(this)
        dialog.setTip("线路选择")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<String> {
            override fun click(value: String, pos: Int) {
                val newApi = HistoryHelper.getApiLineUrl(value)
                if (newApi.isEmpty()) return
                val oldApi = Hawk.get(HawkConfig.API_URL, "")
                Hawk.put(HawkConfig.API_URL, newApi)
                Hawk.put(HawkConfig.LIVE_API_URL, newApi)
                HistoryHelper.setLiveApiHistory(newApi)
                api = newApi
                refreshApiLine()
                dialog.dismiss()
                if (oldApi != newApi) {
                    restartAppAfterConfigChanged()
                }
            }

            override fun getDisplay(value: String): String = HistoryHelper.getApiLineName(value)
        }, SelectDialogAdapter.stringDiff, apiLines, idx)
        dialog.show()
    }

    private fun showHomeSiteDialog() {
        val sites = ApiConfig.get().switchSourceBeanList
        if (sites.isEmpty()) return
        val dialog = SelectDialog<SourceBean>(this)
        dialog.setTip("请选择首页数据源")
        var select = sites.indexOf(ApiConfig.get().homeSourceBean)
        if (select < 0) select = 0
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<SourceBean> {
            override fun click(value: SourceBean, pos: Int) {
                dialog.dismiss()
                ApiConfig.get().setSourceBean(value)
                homeSiteName = ApiConfig.get().homeSourceBean.name
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HOME_SOURCE_CHANGE))
            }

            override fun getDisplay(value: SourceBean): String = value.name
        }, object : DiffUtil.ItemCallback<SourceBean>() {
            override fun areItemsTheSame(oldItem: SourceBean, newItem: SourceBean): Boolean {
                return oldItem === newItem
            }

            override fun areContentsTheSame(oldItem: SourceBean, newItem: SourceBean): Boolean {
                return oldItem.key == newItem.key
            }
        }, sites, select)
        dialog.show()
    }

    private fun showDnsDialog() {
        val dialog = SelectDialog<String>(this)
        dialog.setTip("请选择安全DNS")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<String> {
            override fun click(value: String, pos: Int) {
                Hawk.put(HawkConfig.DOH_URL, pos)
                OkGoHelper.reloadDns()
                IjkMediaPlayer.toggleDotPort(pos > 0)
                dnsIndex = pos
            }

            override fun getDisplay(value: String): String = value
        }, object : DiffUtil.ItemCallback<String>() {
            override fun areItemsTheSame(oldItem: String, newItem: String): Boolean {
                return oldItem == newItem
            }

            override fun areContentsTheSame(oldItem: String, newItem: String): Boolean {
                return oldItem == newItem
            }
        }, OkGoHelper.dnsHttpsList, dnsIndex)
        dialog.show()
    }

    private fun showIjkCodecDialog() {
        val ijkCodes = ApiConfig.get().ijkCodes
        if (ijkCodes.isNullOrEmpty()) return
        val current = Hawk.get(HawkConfig.IJK_CODEC, "硬解码")
        var defaultPos = 0
        for (i in ijkCodes.indices) {
            if (current == ijkCodes[i].name) {
                defaultPos = i
                break
            }
        }
        val dialog = SelectDialog<IJKCode>(this)
        dialog.setTip("请选择IJK解码")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<IJKCode> {
            override fun click(value: IJKCode, pos: Int) {
                value.selected(true)
                ijkCodec = value.name
            }

            override fun getDisplay(value: IJKCode): String = value.name
        }, object : DiffUtil.ItemCallback<IJKCode>() {
            override fun areItemsTheSame(oldItem: IJKCode, newItem: IJKCode): Boolean {
                return oldItem === newItem
            }

            override fun areContentsTheSame(oldItem: IJKCode, newItem: IJKCode): Boolean {
                return oldItem.name == newItem.name
            }
        }, ijkCodes, defaultPos)
        dialog.show()
    }

    private fun showScaleDialog() {
        val scales = arrayListOf(0, 1, 2, 3, 4, 5)
        val dialog = SelectDialog<Int>(this)
        dialog.setTip("请选择默认画面缩放")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
            override fun click(value: Int, pos: Int) {
                Hawk.put(HawkConfig.PLAY_SCALE, value)
                scaleType = value
            }

            override fun getDisplay(value: Int): String = PlayerHelper.getScaleName(value)
        }, intDiff, scales, scaleType)
        dialog.show()
    }

    private fun showPlayerDialog() {
        val players = PlayerHelper.getExistPlayerTypes()
        val current = Hawk.get(HawkConfig.PLAY_TYPE, 2)
        var defaultPos = 0
        val indexes = ArrayList<Int>()
        for (i in players.indices) {
            indexes.add(i)
            if (players[i] == current) defaultPos = i
        }
        val dialog = SelectDialog<Int>(this)
        dialog.setTip("请选择默认播放器")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
            override fun click(value: Int, pos: Int) {
                val type = players[pos]
                Hawk.put(HawkConfig.PLAY_TYPE, type)
                playerType = type
                PlayerHelper.init()
            }

            override fun getDisplay(value: Int): String = PlayerHelper.getPlayerName(players[value])
        }, intDiff, indexes, defaultPos)
        dialog.show()
    }

    private fun showRenderDialog() {
        val renders = arrayListOf(0, 1)
        val dialog = SelectDialog<Int>(this)
        dialog.setTip("请选择默认渲染方式")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
            override fun click(value: Int, pos: Int) {
                Hawk.put(HawkConfig.PLAY_RENDER, value)
                renderType = value
                PlayerHelper.init()
            }

            override fun getDisplay(value: Int): String = PlayerHelper.getRenderName(value)
        }, intDiff, renders, renderType)
        dialog.show()
    }

    private fun showHomeRecDialog() {
        val types = arrayListOf(0, 1, 2)
        val dialog = SelectDialog<Int>(this)
        dialog.setTip("请选择首页列表数据")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
            override fun click(value: Int, pos: Int) {
                Hawk.put(HawkConfig.HOME_REC, value)
                homeRec = value
            }

            override fun getDisplay(value: Int): String = getHomeRecName(value)
        }, intDiff, types, homeRec)
        dialog.show()
    }

    private fun showSearchViewDialog() {
        val types = arrayListOf(0, 1)
        val dialog = SelectDialog<Int>(this)
        dialog.setTip("请选择搜索视图")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
            override fun click(value: Int, pos: Int) {
                Hawk.put(HawkConfig.SEARCH_VIEW, value)
                searchView = value
            }

            override fun getDisplay(value: Int): String = getSearchViewName(value)
        }, intDiff, types, searchView)
        dialog.show()
    }

    private fun showHistoryNumDialog() {
        val types = arrayListOf(0, 1, 2)
        val dialog = SelectDialog<Int>(this)
        dialog.setTip("保留历史记录数量")
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
            override fun click(value: Int, pos: Int) {
                Hawk.put(HawkConfig.HISTORY_NUM, value)
                historyNum = value
            }

            override fun getDisplay(value: Int): String = HistoryHelper.getHistoryNumName(value)
        }, intDiff, types, historyNum)
        dialog.show()
    }

    private fun showDanmuApiDialog() {
        val dialog = DanmuApiDialog(this)
        dialog.setOnListener(object : DanmuApiDialog.OnListener {
            override fun onChange(api: String) {
                refreshDanmuApiText()
            }
        })
        dialog.show()
    }

    private fun showBackupDialog() {
        BackupDialog(this).show()
    }

    private fun showAboutDialog() {
        AboutDialog(this).show()
    }

    private fun downloadWallpaper() {
        val url = ApiConfig.get().wallpaper
        if (url.isEmpty()) return
        OkGo.get<File>(url).execute(object : FileCallback(filesDir.absolutePath, "wp") {
            override fun onSuccess(response: Response<File>) {
                changeWallpaper(true)
            }
        })
    }

    private fun resetWallpaper() {
        val wp = File(filesDir.absolutePath + "/wp")
        if (wp.exists()) wp.delete()
        changeWallpaper(true)
    }

    private fun openLocalConfig(live: Boolean) {
        selectLocalLive = live
        if (!XXPermissions.isGranted(this, Permission.Group.STORAGE)) {
            Toast.makeText(this, "请选择文件前需要先授予存储权限", Toast.LENGTH_SHORT).show()
            XXPermissions.with(this)
                .permission(Permission.Group.STORAGE)
                .request(object : OnPermissionCallback {
                    override fun onGranted(permissions: MutableList<String>, all: Boolean) {
                        if (all) {
                            Toast.makeText(this@SettingActivity, "已获得存储权限", Toast.LENGTH_SHORT).show()
                            openLocalFileActivity(selectLocalLive)
                        }
                    }

                    override fun onDenied(permissions: MutableList<String>, never: Boolean) {
                        if (never) {
                            Toast.makeText(
                                this@SettingActivity,
                                "获取存储权限失败,请在系统设置中开启",
                                Toast.LENGTH_SHORT
                            ).show()
                            XXPermissions.startPermissionActivity(this@SettingActivity, permissions)
                        } else {
                            Toast.makeText(this@SettingActivity, "获取存储权限失败", Toast.LENGTH_SHORT).show()
                        }
                    }
                })
            return
        }
        openLocalFileActivity(live)
    }

    private fun openLocalFileActivity(live: Boolean) {
        val intent = Intent(this, LocalFileActivity::class.java)
        intent.putExtra(LocalFileActivity.EXTRA_LIVE, live)
        startActivityForResult(intent, REQUEST_LOCAL_CONFIG)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_LOCAL_CONFIG || resultCode != RESULT_OK) {
            return
        }
        val uri = data?.data ?: return
        val localApi = localConfigToApi(uri)
        if (localApi.isEmpty()) {
            toast("读取本地配置失败")
            return
        }
        apiDialog?.setLocalApi(localApi, selectLocalLive)
    }

    private fun localConfigToApi(uri: Uri): String {
        var path = getPathFromUri(uri)
        if (path.isNullOrEmpty()) {
            path = copyUriToLocalConfig(uri)
        }
        if (path.isNullOrEmpty()) {
            return ""
        }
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
            if ("file".equals(uri.scheme, true)) {
                return uri.path
            }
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
                    if (!displayName.isNullOrEmpty()) {
                        name = displayName
                    }
                }
            }
        } catch (ignored: Throwable) {
        } finally {
            cursor?.close()
        }
        return name
    }

    private fun clearCache() {
        val cachePath = FileUtils.getCachePath()
        val cacheDir = File(cachePath)
        Thread {
            try {
                ApiConfig.get().clearSpiderCache()
                if (cacheDir.exists()) FileUtils.cleanDirectory(cacheDir)
                FileUtils.clearSpiderCacheFiles()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                runOnUiThread { restartAppAfterCacheCleared() }
            }
        }.start()
    }

    private fun restartAppAfterConfigChanged() {
        toast("配置已切换,即将重新加载!")
        clearConfigSwitchCache()
        handler.postDelayed({
            if (!isFinishing) {
                onBackPressed()
            }
        }, 2500)
    }

    private fun clearConfigSwitchCache() {
        try {
            SourceViewModel.clearRuntimeCache()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun restartAppAfterCacheCleared() {
        Toast.makeText(this, "缓存已清空,即将回到主页!", Toast.LENGTH_LONG).show()
        handler.postDelayed({ restartApp() }, 2500)
    }

    private fun restartApp() {
        val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(intent)
        System.exit(0)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_0) {
            handler.removeCallbacks(resetDevRunnable)
            devPressCount++
            handler.postDelayed(resetDevRunnable, 200)
            if (devPressCount >= 4) {
                debugVisible = true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onBackPressed() {
        if (initialApi == Hawk.get(HawkConfig.API_URL, "")) {
            if (initialHomeRec != Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)) {
                jumpActivity(HomeActivity::class.java, createBundle())
            } else if (initialLiveApi != Hawk.get(HawkConfig.LIVE_API_URL, "")) {
                jumpActivity(HomeActivity::class.java, createBundle())
            }
        } else {
            AppManager.getInstance().finishActivity(HomeActivity::class.java)
            jumpActivity(HomeActivity::class.java)
            finish()
            return
        }
        super.onBackPressed()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    private fun createBundle(): Bundle {
        val bundle = Bundle()
        bundle.putBoolean("useCache", true)
        return bundle
    }

    private fun getHomeRecName(type: Int): String = when (type) {
        1 -> "站点推荐"
        2 -> "观看历史"
        else -> "豆瓣热播"
    }

    private fun getSearchViewName(type: Int): String = if (type == 0) "文字列表" else "缩略图"

    companion object {
        private const val REQUEST_LOCAL_CONFIG = 1001
    }
}
