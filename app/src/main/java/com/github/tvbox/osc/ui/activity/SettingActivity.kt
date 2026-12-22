package com.github.tvbox.osc.ui.activity

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.drama.DramaSpikeActivity
import com.github.tvbox.osc.ui.component.BlinkComponent
import com.github.tvbox.osc.ui.component.BrandColorDialog
import com.github.tvbox.osc.ui.component.DramaSourceDialog
import com.github.tvbox.osc.ui.component.GlassSurface
import com.github.tvbox.osc.ui.component.HomeAction
import com.github.tvbox.osc.ui.component.HomeBottomNav
import com.github.tvbox.osc.ui.component.MainNav
import com.github.tvbox.osc.ui.component.SettingsRow
import com.github.tvbox.osc.ui.component.SettingsSectionTitle
import com.github.tvbox.osc.ui.component.ThemePickerDialog
import com.github.tvbox.osc.ui.theme.BlinkAccents
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.theme.BlinkDimens
import com.github.tvbox.osc.ui.theme.BlinkShapes
import com.github.tvbox.osc.ui.theme.BlinkThemePack
import com.github.tvbox.osc.ui.theme.BlinkThemePacks
import com.github.tvbox.osc.ui.theme.LocalBlinkTheme
import com.github.tvbox.osc.ui.theme.LocalBlinkTypography
import com.github.tvbox.osc.ui.theme.UiPrefs
import androidx.recyclerview.widget.DiffUtil
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.api.DanmakuApi
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.bean.IJKCode
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter
import com.github.tvbox.osc.ui.dialog.AboutDialog
import com.github.tvbox.osc.ui.dialog.BackupDialog
import com.github.tvbox.osc.ui.dialog.DanmuApiDialog
import com.github.tvbox.osc.ui.dialog.SelectDialog
import com.github.tvbox.osc.ui.dialog.UpdateDialog
import com.github.tvbox.osc.ui.dialog.XWalkInitDialog
import com.github.tvbox.osc.util.AppManager
import com.github.tvbox.osc.util.AppUpdate
import com.github.tvbox.osc.util.DanmuHelper
import com.github.tvbox.osc.util.DramaSites
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.HistoryHelper
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.PlayerHelper
import com.github.tvbox.osc.viewmodel.SourceViewModel
import androidx.core.view.WindowCompat
import com.lzy.okgo.OkGo
import com.lzy.okgo.callback.FileCallback
import com.lzy.okgo.model.Response
import com.orhanobut.hawk.Hawk
import org.greenrobot.eventbus.EventBus
import tv.danmaku.ijk.media.player.IjkMediaPlayer
import java.io.File

/**
 * 我的（设置）页（Compose）：所有配置项与原有行为一致，弹窗沿用既有实现
 */
class SettingActivity : ComposeActivity() {

    private companion object {
        const val PAGE_HOME = 0
        const val PAGE_CONTENT = 1
        const val PAGE_PLAYER = 2
        const val PAGE_APPEARANCE = 3
        const val PAGE_NETWORK = 4
        const val PAGE_DATA = 5
        const val PAGE_ABOUT = 6
        const val PAGE_DEBUG = 7
    }

    private var subPage by mutableStateOf(PAGE_HOME)
    private var debugVisible by mutableStateOf(false)
    private var debugOpen by mutableStateOf(false)
    private var api by mutableStateOf("")
    private var apiLineShown by mutableStateOf(false)
    private var apiLineName by mutableStateOf("")
    private var homeSiteName by mutableStateOf("")
    private var dramaSourceText by mutableStateOf("")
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
    private var introOutroSkip by mutableStateOf(true)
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
        refreshDramaSourceText()
        defaultLoadLive = Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false)
        homeRec = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)
        homeRecStyle = Hawk.get(HawkConfig.HOME_REC_STYLE, false)
        searchView = Hawk.get(HawkConfig.SEARCH_VIEW, 0)
        fastSearch = Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)
        playerType = Hawk.get(HawkConfig.PLAY_TYPE, 2)
        ijkCodec = Hawk.get(HawkConfig.IJK_CODEC, "硬解码")
        m3u8Purify = Hawk.get(HawkConfig.M3U8_PURIFY, true)
        danmuOpen = DanmuHelper.isOpen()
        refreshApiLine()
        refreshDanmuApiText()
        renderType = Hawk.get(HawkConfig.PLAY_RENDER, 0)
        autoSwitchLine = Hawk.get(HawkConfig.AUTO_SWITCH_LINE, true)
        introOutroSkip = Hawk.get(HawkConfig.INTRO_OUTRO_SKIP, true)
        dnsIndex = Hawk.get(HawkConfig.DOH_URL, 0)
        parseWebView = Hawk.get(HawkConfig.PARSE_WEBVIEW, true)
        historyMerge = Hawk.get(HawkConfig.HISTORY_MERGE, false)
        historyNum = Hawk.get(HawkConfig.HISTORY_NUM, 0)
        scaleType = Hawk.get(HawkConfig.PLAY_SCALE, 0)
        showPreview = Hawk.get(HawkConfig.SHOW_PREVIEW, true)
        ijkCachePlay = Hawk.get(HawkConfig.IJK_CACHE_PLAY, false)
    }

    private fun refreshDramaSourceText() {
        val count = DramaSites.enabledSites().size
        dramaSourceText = "${count} 个站点 · ${DramaSites.rulesText()}"
    }

    @Composable
    override fun Content() {
        val ui = LocalBlinkTheme.current.prefs
        var showThemePicker by remember { mutableStateOf(false) }
        var showBrandColor by remember { mutableStateOf(false) }
        var showDramaSourceDialog by remember { mutableStateOf(false) }
        val navActions = remember { MainNav.items(this@SettingActivity) }
        DisposableEffect(subPage) {
            applySystemBars(subPage == PAGE_HOME)
            onDispose { }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when (subPage) {
                PAGE_CONTENT -> SettingsPage("内容设置", "站点、短剧与搜索") {
                    SettingsList {
                        item { SettingsGroupLabel("站点与线路") }
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "首页站源",
                                    value = homeSiteName,
                                    iconRes = R.drawable.icon_home,
                                    onClick = { guard { showHomeSiteDialog() } }
                                )
                                if (apiLineShown) {
                                    SettingsRow(
                                        title = "线路选择",
                                        value = apiLineName,
                                        iconRes = R.drawable.icon_transfer,
                                        onClick = { guard { showApiLineDialog() } }
                                    )
                                }
                                SettingsRow(
                                    title = "短剧源",
                                    value = dramaSourceText,
                                    iconRes = R.drawable.icon_drama,
                                    onClick = { guard { showDramaSourceDialog = true } },
                                    showDivider = false
                                )
                            }
                        }
                        item { SettingsGroupLabel("首页与搜索") }
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "首页布局",
                                    value = HOME_LAYOUT_NAMES.getOrElse(ui.homeLayout) { "" },
                                    iconRes = R.drawable.icon_live,
                                    onClick = {
                                        showUiOption("首页布局", HOME_LAYOUT_NAMES, ui.homeLayout) {
                                            ui.setHomeLayout(it)
                                            Hawk.put(HawkConfig.HOME_REC_STYLE, it == 2)
                                            homeRecStyle = it == 2
                                        }
                                    }
                                )
                                SettingsRow(
                                    title = "卡片密度",
                                    value = DENSITY_NAMES.getOrElse(ui.cardDensity) { "" },
                                    iconRes = R.drawable.icon_collect,
                                    onClick = {
                                        showUiOption("卡片密度", DENSITY_NAMES, ui.cardDensity) {
                                            ui.setCardDensity(it)
                                        }
                                    }
                                )
                                SettingsRow(
                                    title = "首页推荐",
                                    value = getHomeRecName(homeRec),
                                    iconRes = R.drawable.icon_collect,
                                    onClick = { guard { showHomeRecDialog() } }
                                )
                                SettingsRow(
                                    title = "下次进入",
                                    value = if (defaultLoadLive) "直播" else "点播",
                                    iconRes = R.drawable.icon_play,
                                    onClick = { toggleDefaultLoadLive() }
                                )
                                SettingsRow(
                                    title = "搜索展示",
                                    value = getSearchViewName(searchView),
                                    iconRes = R.drawable.icon_search,
                                    onClick = { guard { showSearchViewDialog() } }
                                )
                                SettingsRow(
                                    title = "聚合搜索",
                                    value = if (fastSearch) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_search,
                                    checked = fastSearch,
                                    onCheckedChange = { toggleFastSearch() },
                                    showDivider = false
                                )
                            }
                        }
                    }
                }
                PAGE_PLAYER -> SettingsPage("播放设置", "播放器、画面与增强") {
                    SettingsList {
                        item { SettingsGroupLabel("播放器与画面") }
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "播放器",
                                    value = PlayerHelper.getPlayerName(playerType),
                                    iconRes = R.drawable.icon_video,
                                    onClick = { guard { showPlayerDialog() } }
                                )
                                SettingsRow(
                                    title = "IJK 解码方式",
                                    value = ijkCodec,
                                    iconRes = R.drawable.icon_setting,
                                    onClick = { guard { showIjkCodecDialog() } }
                                )
                                SettingsRow(
                                    title = "渲染方式",
                                    value = PlayerHelper.getRenderName(renderType),
                                    iconRes = R.drawable.icon_filter,
                                    onClick = { guard { showRenderDialog() } }
                                )
                                SettingsRow(
                                    title = "画面缩放",
                                    value = PlayerHelper.getScaleName(scaleType),
                                    iconRes = R.drawable.icon_video,
                                    onClick = { guard { showScaleDialog() } }
                                )
                                SettingsRow(
                                    title = "窗口预览",
                                    value = if (showPreview) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_live,
                                    checked = showPreview,
                                    onCheckedChange = { toggleShowPreview() },
                                    showDivider = false
                                )
                            }
                        }
                        item { SettingsGroupLabel("播放增强") }
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "IJK 缓存",
                                    value = if (ijkCachePlay) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_clear,
                                    checked = ijkCachePlay,
                                    onCheckedChange = { toggleIjkCachePlay() }
                                )
                                SettingsRow(
                                    title = "自动换线",
                                    value = if (autoSwitchLine) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_transfer,
                                    checked = autoSwitchLine,
                                    onCheckedChange = { toggleAutoSwitchLine() }
                                )
                                SettingsRow(
                                    title = "片头片尾",
                                    value = if (introOutroSkip) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_rotate,
                                    checked = introOutroSkip,
                                    onCheckedChange = { toggleIntroOutroSkip() }
                                )
                                SettingsRow(
                                    title = "去广告",
                                    value = if (m3u8Purify) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_clear,
                                    checked = m3u8Purify,
                                    onCheckedChange = { toggleM3u8Purify() }
                                )
                                SettingsRow(
                                    title = "弹幕",
                                    value = if (danmuOpen) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_transfer,
                                    checked = danmuOpen,
                                    onCheckedChange = { toggleDanmu() }
                                )
                                SettingsRow(
                                    title = "弹幕地址",
                                    value = danmuApiText,
                                    iconRes = R.drawable.icon_push,
                                    onClick = { guard { showDanmuApiDialog() } },
                                    showDivider = false
                                )
                            }
                        }
                    }
                }
                PAGE_APPEARANCE -> SettingsPage("外观设置", "主题、品牌色与布局") {
                    SettingsList {
                        item {
                            Column {
                                SettingCard {
                                    SettingsRow(
                                        title = "主题",
                                        value = BlinkThemePacks.of(ui.themePack).name,
                                        iconRes = R.drawable.icon_filter_color,
                                        onClick = { showThemePicker = true }
                                    )
                                    SettingsRow(
                                        title = "动态取色",
                                        value = if (ui.dynamicColor) "按海报主色生成主题" else "已关闭",
                                        iconRes = R.drawable.icon_filter_color,
                                        checked = ui.dynamicColor,
                                        onCheckedChange = { ui.setDynamicColor(it) }
                                    )
                                    SettingsRow(
                                        title = "品牌色",
                                        value = getAccentName(ui.themeAccent),
                                        iconRes = R.drawable.icon_filter_color,
                                        onClick = { showBrandColor = true }
                                    )
                                    SettingsRow(
                                        title = "玻璃模糊",
                                        value = if (ui.blur) "已开启" else "纯半透明",
                                        iconRes = R.drawable.icon_setting,
                                        checked = ui.blur,
                                        onCheckedChange = { ui.setBlur(it) }
                                    )
                                    SettingsRow(
                                        title = "背景",
                                        value = BG_MODE_NAMES.getOrElse(ui.bgMode) { "" },
                                        iconRes = R.drawable.icon_push,
                                        onClick = {
                                            showUiOption("背景", BG_MODE_NAMES + "恢复默认背景", ui.bgMode) { index ->
                                                if (index >= BG_MODE_NAMES.size) {
                                                    resetWallpaper()
                                                } else {
                                                    ui.setBgMode(index)
                                                    if (index == 1) downloadWallpaper()
                                                }
                                            }
                                        }
                                    )
                                    SettingsRow(
                                        title = "字号缩放",
                                        value = FONT_SCALE_NAMES.getOrElse(ui.fontScaleIndex) { "" },
                                        iconRes = R.drawable.icon_search,
                                        onClick = {
                                            showUiOption("字号缩放", FONT_SCALE_NAMES, ui.fontScaleIndex) {
                                                ui.setFontScale(it)
                                            }
                                        }
                                    )
                                    SettingsRow(
                                        title = "动效",
                                        value = MOTION_NAMES.getOrElse(ui.motionLevel) { "" },
                                        iconRes = R.drawable.icon_transfer,
                                        onClick = {
                                            showUiOption("动效", MOTION_NAMES, ui.motionLevel) {
                                                ui.setMotionLevel(it)
                                            }
                                        },
                                        showDivider = false
                                    )
                                }
                                Text(
                                    text = "字号缩放仅作用于应用内页面，部分旧版弹窗不跟随；关闭模糊与动效后滚动更顺。",
                                    color = BlinkColors.TextTertiary,
                                    style = LocalBlinkTypography.current.caption,
                                    modifier = Modifier.padding(
                                        start = BlinkDimens.Space4,
                                        top = BlinkDimens.Space8
                                    )
                                )
                            }
                        }
                    }
                }
                PAGE_NETWORK -> SettingsPage("网络与解析", "安全 DNS 与嗅探方式") {
                    SettingsList {
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "安全 DNS",
                                    value = OkGoHelper.dnsHttpsList.getOrElse(dnsIndex) { "默认" },
                                    iconRes = R.drawable.icon_setting,
                                    onClick = { guard { showDnsDialog() } }
                                )
                                SettingsRow(
                                    title = "嗅探 Webview",
                                    value = if (parseWebView) "系统" else "XWalk",
                                    iconRes = R.drawable.icon_setting,
                                    onClick = { guard { toggleParseWebView() } },
                                    showDivider = false
                                )
                            }
                        }
                    }
                }
                PAGE_DATA -> SettingsPage("数据", "历史记录、缓存与备份") {
                    SettingsList {
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "历史记录",
                                    value = HistoryHelper.getHistoryNumName(historyNum),
                                    iconRes = R.drawable.icon_history,
                                    onClick = { guard { showHistoryNumDialog() } }
                                )
                                SettingsRow(
                                    title = "历史合并",
                                    value = if (historyMerge) "已开启" else "已关闭",
                                    iconRes = R.drawable.icon_history,
                                    checked = historyMerge,
                                    onCheckedChange = { toggleHistoryMerge() }
                                )
                                SettingsRow(
                                    title = "清空缓存",
                                    value = "清理缓存文件",
                                    iconRes = R.drawable.icon_delete,
                                    onClick = { guard { clearCache() } }
                                )
                                SettingsRow(
                                    title = "数据备份",
                                    value = "导出或恢复配置",
                                    iconRes = R.drawable.icon_push,
                                    onClick = { guard { showBackupDialog() } },
                                    showDivider = false
                                )
                            }
                        }
                    }
                }
                PAGE_ABOUT -> SettingsPage("关于", "版本、更新与开源说明") {
                    SettingsList {
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "版本",
                                    value = "v${getVersionName()}",
                                    iconRes = R.drawable.icon_setting
                                )
                                SettingsRow(
                                    title = "检查更新",
                                    value = "在线更新",
                                    iconRes = R.drawable.icon_rotate,
                                    onClick = { guard { checkAppUpdate() } }
                                )
                                SettingsRow(
                                    title = "关于",
                                    value = "开源说明与致谢",
                                    iconRes = R.drawable.icon_collect,
                                    onClick = { guard { showAboutDialog() } },
                                    showDivider = false
                                )
                            }
                        }
                    }
                }
                PAGE_DEBUG -> SettingsPage("调试", "调试模式与短剧接口自检") {
                    SettingsList {
                        item {
                            SettingCard {
                                SettingsRow(
                                    title = "调试模式",
                                    value = if (debugOpen) "已打开" else "已关闭",
                                    iconRes = R.drawable.icon_setting,
                                    checked = debugOpen,
                                    onCheckedChange = { toggleDebug() }
                                )
                                SettingsRow(
                                    title = "短剧接口自检",
                                    value = "开发用",
                                    iconRes = R.drawable.icon_rotate,
                                    onClick = {
                                        guard { jumpActivity(DramaSpikeActivity::class.java) }
                                    },
                                    showDivider = false
                                )
                            }
                        }
                    }
                }
                else -> SettingsHome(ui)
            }
            if (subPage == PAGE_HOME) {
                MilkDock(
                    actions = navActions,
                    onAction = { MainNav.navigate(this@SettingActivity, it, MainNav.KEY_SETTING) },
                    selectedKey = MainNav.KEY_SETTING,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            } else {
                HomeBottomNav(
                    actions = navActions,
                    onAction = { MainNav.navigate(this@SettingActivity, it, MainNav.KEY_SETTING) },
                    selectedKey = MainNav.KEY_SETTING,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
            if (showThemePicker) {
                ThemePickerDialog(
                    current = ui.themePack,
                    onPick = {
                        ui.setThemePack(it)
                        showThemePicker = false
                    },
                    onDismiss = { showThemePicker = false }
                )
            }
            if (showBrandColor) {
                BrandColorDialog(
                    current = ui.themeAccent,
                    customHex = ui.customAccentHex,
                    onPick = {
                        ui.setThemeAccent(it)
                        showBrandColor = false
                    },
                    onPickCustom = { hex ->
                        ui.setCustomAccent(hex)
                        ui.setThemeAccent(BlinkAccents.ID_CUSTOM)
                        showBrandColor = false
                    },
                    onDismiss = { showBrandColor = false }
                )
            }
            if (showDramaSourceDialog) {
                DramaSourceDialog(
                    sites = ApiConfig.get().sourceBeanList,
                    onDismiss = { showDramaSourceDialog = false },
                    onSaved = { refreshDramaSourceText() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applySystemBars(subPage == PAGE_HOME)
    }

    /** 首页（乳白玻璃页）使用浅色系统栏，其余二级页保持原有深色系统栏 */
    private fun applySystemBars(light: Boolean) {
        try {
            val window = window
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (light) {
                window.statusBarColor = android.graphics.Color.parseColor("#F8E4D6")
                window.navigationBarColor = android.graphics.Color.parseColor("#F8ECE4")
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            } else {
                window.statusBarColor = android.graphics.Color.parseColor("#0A0C10")
                window.navigationBarColor = android.graphics.Color.parseColor("#0A0C10")
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        } catch (_: Throwable) {
        }
    }

    /** 旧版我的页（保留备用） */
    @Composable
    private fun LegacySettingsHome(ui: UiPrefs) {
        val typography = LocalBlinkTypography.current
        val theme = LocalBlinkTheme.current
        val pack = BlinkThemePacks.of(ui.themePack)
        val gradient = theme.accentGradient
        val accentMain = gradient.getOrElse(0) { theme.accent }
        val accentMid = gradient.getOrElse(1) { theme.accent }
        val accentEnd = gradient.getOrElse(2) { BlinkColors.BrandSecondary }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = BlinkDimens.PageHorizontal),
            contentPadding = PaddingValues(
                top = BlinkDimens.Space16,
                bottom = BlinkComponent.DockHeight + BlinkDimens.Space24
            ),
            horizontalArrangement = Arrangement.spacedBy(BlinkDimens.Space12),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space12)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                ProfileHeroCard(
                    version = getVersionName(),
                    siteName = homeSiteName.ifEmpty { "未配置站点" },
                    playerName = PlayerHelper.getPlayerName(playerType),
                    themeName = pack.name
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                AppearanceFeatureCard(
                    pack = pack,
                    accentName = getAccentName(ui.themeAccent),
                    fontScaleName = FONT_SCALE_NAMES.getOrElse(ui.fontScaleIndex) { "" },
                    onClick = { subPage = PAGE_APPEARANCE }
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                ConfigEntryCard(
                    api = api.ifEmpty { "接口、订阅与线路" },
                    onClick = { guard { jumpActivity(ConfigManagerActivity::class.java) } }
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(
                        start = BlinkDimens.Space4,
                        top = BlinkDimens.Space8,
                        bottom = BlinkDimens.Space2
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = 12.dp)
                            .clip(BlinkShapes.Capsule)
                            .background(theme.accent)
                    )
                    Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                    Text(
                        text = "功能设置",
                        color = BlinkColors.TextPrimary,
                        style = typography.body.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${if (debugVisible) 6 else 5} 个分类",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption
                    )
                }
            }
            item {
                GridEntry(
                    iconRes = R.drawable.icon_home,
                    title = "内容设置",
                    subtitle = "$homeSiteName · ${getHomeRecName(homeRec)}",
                    badge = "01",
                    tone = accentMain
                ) { subPage = PAGE_CONTENT }
            }
            item {
                GridEntry(
                    iconRes = R.drawable.icon_video,
                    title = "播放设置",
                    subtitle = "${PlayerHelper.getPlayerName(playerType)} · $ijkCodec",
                    badge = "02",
                    tone = accentMid
                ) { subPage = PAGE_PLAYER }
            }
            item {
                GridEntry(
                    iconRes = R.drawable.icon_push,
                    title = "网络与解析",
                    subtitle = "DNS · 嗅探 ${if (parseWebView) "系统" else "XWalk"}",
                    badge = "03",
                    tone = accentEnd
                ) { subPage = PAGE_NETWORK }
            }
            item {
                GridEntry(
                    iconRes = R.drawable.icon_history,
                    title = "数据",
                    subtitle = "历史记录 · 缓存 · 备份",
                    badge = "04",
                    tone = accentMid
                ) { subPage = PAGE_DATA }
            }
            if (debugVisible) {
                item {
                    GridEntry(
                        iconRes = R.drawable.icon_collect,
                        title = "关于",
                        subtitle = "版本 v${getVersionName()} · 检查更新",
                        badge = "05",
                        tone = accentMain
                    ) { subPage = PAGE_ABOUT }
                }
                item {
                    GridEntry(
                        iconRes = R.drawable.icon_rotate,
                        title = "调试",
                        subtitle = "调试模式 · 短剧接口自检",
                        badge = "06",
                        tone = accentEnd
                    ) { subPage = PAGE_DEBUG }
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    GridEntry(
                        iconRes = R.drawable.icon_collect,
                        title = "关于 BlinkBox",
                        subtitle = "版本 v${getVersionName()} · 检查更新 · 开源说明",
                        badge = "05",
                        tone = accentMain,
                        wide = true
                    ) { subPage = PAGE_ABOUT }
                }
            }
        }
    }

    /** 我的：乳白色液态玻璃，整张面板承载配置 / 外观 / 功能入口 */
    @Composable
    private fun SettingsHome(ui: UiPrefs) {
        val pack = BlinkThemePacks.of(ui.themePack)
        val version = getVersionName()
        val siteName = homeSiteName.ifEmpty { "未配置站点" }
        val playerName = PlayerHelper.getPlayerName(playerType)
        val accentName = getAccentName(ui.themeAccent)
        val fontScaleName = FONT_SCALE_NAMES.getOrElse(ui.fontScaleIndex) { "" }
        MorningBackdrop {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 18.dp,
                    bottom = BlinkComponent.DockHeight + 28.dp
                )
            ) {
                item {
                    MilkHeader(version = version)
                }
                item { Spacer(modifier = Modifier.height(14.dp)) }
                item {
                    MilkPanel(
                        version = version,
                        siteName = siteName,
                        playerName = playerName,
                        packName = pack.name,
                        accentName = accentName,
                        fontScaleName = fontScaleName,
                        api = api,
                        debugVisible = debugVisible,
                        contentSubtitle = "$siteName · ${getHomeRecName(homeRec)}",
                        playerSubtitle = "$playerName · $ijkCodec",
                        networkSubtitle = "DNS · 嗅探 ${if (parseWebView) "系统" else "XWalk"}",
                        aboutSubtitle = "版本 v$version · 检查更新 · 开源说明",
                        onAppearance = { subPage = PAGE_APPEARANCE },
                        onContent = { subPage = PAGE_CONTENT },
                        onPlayer = { subPage = PAGE_PLAYER },
                        onNetwork = { subPage = PAGE_NETWORK },
                        onData = { subPage = PAGE_DATA },
                        onConfig = { guard { jumpActivity(ConfigManagerActivity::class.java) } },
                        onAbout = { subPage = PAGE_ABOUT },
                        onDebug = { subPage = PAGE_DEBUG }
                    )
                }
                item {
                    Text(
                        text = "LIQUID MORNING  ·  BLINKBOX v$version",
                        color = Color(0xFF7C606E),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    )
                }
            }
        }
    }

    /** 日出流体渐变背景 */
    @Composable
    private fun MorningBackdrop(content: @Composable () -> Unit) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width.coerceAtLeast(1f)
                    val h = size.height.coerceAtLeast(1f)
                    val base = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFFF6EC),
                            Color(0xFFFCE9DE),
                            Color(0xFFF2E7FF),
                            Color(0xFFE9F5FF),
                            Color(0xFFFFEEF4)
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                    val glowPeach = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFB27E).copy(alpha = 0.62f), Color.Transparent),
                        center = Offset(w * 0.16f, h * 0.12f),
                        radius = w * 0.95f
                    )
                    val glowLilac = Brush.radialGradient(
                        colors = listOf(Color(0xFFB79AFF).copy(alpha = 0.50f), Color.Transparent),
                        center = Offset(w * 0.92f, h * 0.22f),
                        radius = w * 0.85f
                    )
                    val glowSky = Brush.radialGradient(
                        colors = listOf(Color(0xFF88D4FF).copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(w * 0.86f, h * 0.68f),
                        radius = w * 0.88f
                    )
                    val glowRose = Brush.radialGradient(
                        colors = listOf(Color(0xFFFFA2C6).copy(alpha = 0.50f), Color.Transparent),
                        center = Offset(w * 0.12f, h * 0.88f),
                        radius = w * 0.85f
                    )
                    onDrawBehind {
                        drawRect(base)
                        drawRect(glowPeach)
                        drawRect(glowLilac)
                        drawRect(glowSky)
                        drawRect(glowRose)
                    }
                }
        ) {
            content()
        }
    }

    @Composable
    private fun MilkHeader(version: String) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "BLINKBOX  ·  v$version",
                    color = Color(0xFF7E52A8),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        text = "我的",
                        color = Color(0xFF2A1E26),
                        fontSize = 33.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Liquid Morning",
                        color = Color(0xFF7C525C),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Serif,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Text(
                    text = "管理你的观影世界",
                    color = Color(0xFF74626C),
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.46f))
                        .border(1.2.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFFFFB882), Color(0xFFFF76AA), Color(0xFFA07CFF))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_person),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .align(Alignment.BottomEnd)
                        .offset(x = (-1).dp, y = (-1).dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4EDC96))
                        .border(2.dp, Color.White, CircleShape)
                )
            }
        }
    }

    @Composable
    private fun MilkPanel(
        version: String,
        siteName: String,
        playerName: String,
        packName: String,
        accentName: String,
        fontScaleName: String,
        api: String,
        debugVisible: Boolean,
        contentSubtitle: String,
        playerSubtitle: String,
        networkSubtitle: String,
        aboutSubtitle: String,
        onAppearance: () -> Unit,
        onContent: () -> Unit,
        onPlayer: () -> Unit,
        onNetwork: () -> Unit,
        onData: () -> Unit,
        onConfig: () -> Unit,
        onAbout: () -> Unit,
        onDebug: () -> Unit
    ) {
        val panelShape = RoundedCornerShape(30.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(18.dp, panelShape)
                .clip(panelShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.58f),
                            Color(0xFFFFFAF6).copy(alpha = 0.46f),
                            Color.White.copy(alpha = 0.52f)
                        )
                    )
                )
                .border(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.92f), Color.White.copy(alpha = 0.55f))
                    ),
                    shape = panelShape
                )
        ) {
            // 当前配置
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                Text(
                    text = "当前配置",
                    color = Color(0xFF846E78),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 9.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ConfigMetric("当前站源", siteName, Modifier.weight(1f))
                    Box(
                        Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(Color(0xFF7A5A68).copy(alpha = 0.22f))
                    )
                    ConfigMetric("播放器", playerName, Modifier.weight(1f).padding(start = 12.dp))
                    Box(
                        Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(Color(0xFF7A5A68).copy(alpha = 0.22f))
                    )
                    ConfigMetric("主题", packName, Modifier.weight(1f).padding(start = 12.dp))
                }
            }
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF7A5A68).copy(alpha = 0.18f))
            )
            // 外观主推
            val appearanceShape = RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .fillMaxWidth()
                    .clip(appearanceShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFFFFE8DC).copy(alpha = 0.76f),
                                Color(0xFFFFDDEC).copy(alpha = 0.60f),
                                Color(0xFFE4DCFF).copy(alpha = 0.58f)
                            )
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.86f), appearanceShape)
                    .clickable(onClick = onAppearance)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFFFBC86), Color(0xFFFF74AA), Color(0xFF9C7CFF))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_filter_color),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "外观设置",
                            color = Color(0xFF2A1E26),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(BlinkShapes.Capsule)
                                .background(Color(0xFF7E52A8))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "美化中心",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Text(
                        text = "$packName · $accentName · 字号 $fontScaleName",
                        color = Color(0xFF5A4250),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                    Text(
                        text = "主题 / 品牌色 / 壁纸 / 动效",
                        color = Color(0xFF806A76),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.48f))
                        .border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_chevron_down),
                        contentDescription = null,
                        tint = Color(0xFF7E52A8),
                        modifier = Modifier
                            .size(12.dp)
                            .rotate(-90f)
                    )
                }
            }
            // 功能设置
            Text(
                text = "功能设置",
                color = Color(0xFF846E78),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.padding(start = 18.dp, top = 2.dp, bottom = 4.dp)
            )
            MilkSettingRow(
                iconRes = R.drawable.icon_home,
                title = "内容设置",
                subtitle = contentSubtitle,
                tileColor = Color(0xFFFFBA82),
                iconColor = Color(0xFFB06438),
                onClick = onContent
            )
            MilkSettingRow(
                iconRes = R.drawable.icon_video,
                title = "播放设置",
                subtitle = playerSubtitle,
                tileColor = Color(0xFF96C4FF),
                iconColor = Color(0xFF406CAC),
                onClick = onPlayer
            )
            MilkSettingRow(
                iconRes = R.drawable.icon_push,
                title = "网络与解析",
                subtitle = networkSubtitle,
                tileColor = Color(0xFF8CE4C4),
                iconColor = Color(0xFF2C886C),
                onClick = onNetwork
            )
            MilkSettingRow(
                iconRes = R.drawable.icon_history,
                title = "数据",
                subtitle = "历史记录 · 缓存 · 备份",
                tileColor = Color(0xFFFFA8CE),
                iconColor = Color(0xFFA44A7E),
                onClick = onData
            )
            MilkSettingRow(
                iconRes = R.drawable.icon_setting,
                title = "配置管理",
                subtitle = api.ifEmpty { "接口、订阅与线路" },
                tileColor = Color(0xFFB8ACFF),
                iconColor = Color(0xFF6650A0),
                pill = if (api.isNotEmpty()) "管理" else null,
                onClick = onConfig
            )
            MilkSettingRow(
                iconRes = R.drawable.icon_collect,
                title = "关于 BlinkBox",
                subtitle = aboutSubtitle,
                tileColor = Color(0xFFFFC48C),
                iconColor = Color(0xFF8E603A),
                showDivider = debugVisible,
                onClick = onAbout
            )
            if (debugVisible) {
                MilkSettingRow(
                    iconRes = R.drawable.icon_rotate,
                    title = "调试",
                    subtitle = "调试模式 · 短剧接口自检",
                    tileColor = Color(0xFFD8D0FF),
                    iconColor = Color(0xFF6B5CA5),
                    showDivider = false,
                    onClick = onDebug
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    @Composable
    private fun ConfigMetric(label: String, value: String, modifier: Modifier = Modifier) {
        Column(modifier = modifier) {
            Text(
                text = label,
                color = Color(0xFF84707A),
                fontSize = 9.8.sp
            )
            Text(
                text = value,
                color = Color(0xFF2A1E26),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }

    @Composable
    private fun MilkSettingRow(
        iconRes: Int,
        title: String,
        subtitle: String,
        tileColor: Color,
        iconColor: Color,
        pill: String? = null,
        showDivider: Boolean = true,
        onClick: () -> Unit
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(tileColor.copy(alpha = 0.72f), tileColor.copy(alpha = 0.38f))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color(0xFF2A1E26),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = Color(0xFF74626C),
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                }
                if (pill != null) {
                    Box(
                        modifier = Modifier
                            .clip(BlinkShapes.Capsule)
                            .background(Color(0xFF7E52A8).copy(alpha = 0.14f))
                            .border(1.dp, Color(0xFF7E52A8).copy(alpha = 0.34f), BlinkShapes.Capsule)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = pill,
                            color = Color(0xFF7E52A8),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                } else {
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Icon(
                    painter = painterResource(id = R.drawable.icon_chevron_down),
                    contentDescription = null,
                    tint = Color(0xFF8C7480),
                    modifier = Modifier
                        .size(12.dp)
                        .rotate(-90f)
                )
            }
            if (showDivider) {
                Box(
                    modifier = Modifier
                        .padding(start = 64.dp, end = 12.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFF7A5A68).copy(alpha = 0.14f))
                )
            }
        }
    }

    /** 乳白色悬浮玻璃 Dock（仅我的首页使用） */
    @Composable
    private fun MilkDock(
        actions: List<HomeAction>,
        onAction: (String) -> Unit,
        selectedKey: String = "",
        modifier: Modifier = Modifier
    ) {
        val typography = LocalBlinkTypography.current
        val shape = RoundedCornerShape(30.dp)
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(BlinkComponent.DockHeight)
                .shadow(16.dp, shape)
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.84f),
                            Color(0xFFFFF7F1).copy(alpha = 0.74f),
                            Color.White.copy(alpha = 0.84f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(Color.White, Color.White.copy(alpha = 0.62f))
                    ),
                    shape = shape
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions.forEach { item ->
                    val selected = item.key == selectedKey
                    val itemShape = RoundedCornerShape(24.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(itemShape)
                            .then(
                                if (selected) {
                                    Modifier
                                        .background(Color.White.copy(alpha = 0.78f))
                                        .border(1.dp, Color.White, itemShape)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onAction(item.key) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painter = painterResource(id = item.icon),
                            contentDescription = item.label,
                            tint = if (selected) Color(0xFF2A1E26) else Color(0xFF6C5862),
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = item.label,
                            color = if (selected) Color(0xFF2A1E26) else Color(0xFF6C5862),
                            style = typography.caption.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }

    /** 我的顶部个人卡片：头像 + 版本 + 当前配置概览 */
    @Composable
    private fun ProfileHeroCard(version: String, siteName: String, playerName: String, themeName: String) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        val shape = RoundedCornerShape(26.dp)
        val gradient = theme.accentGradient
        val accent = gradient.getOrElse(0) { theme.accent }
        val accent2 = gradient.getOrElse(1) { theme.accent }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.34f),
                            accent2.copy(alpha = 0.16f),
                            BlinkColors.Card.copy(alpha = 0.94f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f))
                    ),
                    shape = shape
                )
                .padding(BlinkDimens.Space20)
        ) {
            // 装饰光斑与圆环
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 42.dp, y = (-46).dp)
                    .clip(BlinkShapes.Capsule)
                    .background(accent.copy(alpha = 0.14f))
            )
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 18.dp, y = 22.dp)
                    .clip(BlinkShapes.Capsule)
                    .border(1.dp, Color.White.copy(alpha = 0.10f), BlinkShapes.Capsule)
            )
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(19.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(19.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_person),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(BlinkDimens.Space12))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "我的",
                                color = BlinkColors.TextPrimary,
                                style = typography.title
                            )
                            Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                            Box(
                                modifier = Modifier
                                    .clip(BlinkShapes.Capsule)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = BlinkDimens.Space8, vertical = BlinkDimens.Space2)
                            ) {
                                Text(
                                    text = "v$version",
                                    color = Color.White.copy(alpha = 0.9f),
                                    style = typography.caption.copy(fontWeight = FontWeight.Medium)
                                )
                            }
                        }
                        Text(
                            text = "BlinkBox · 管理你的观影世界",
                            color = BlinkColors.TextPrimary.copy(alpha = 0.72f),
                            style = typography.caption,
                            modifier = Modifier.padding(top = BlinkDimens.Space2)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(BlinkDimens.Space16))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.20f))
                        .padding(vertical = BlinkDimens.Space12),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroMetric(label = "当前站源", value = siteName, modifier = Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(24.dp).background(Color.White.copy(alpha = 0.10f)))
                    HeroMetric(label = "播放器", value = playerName, modifier = Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(24.dp).background(Color.White.copy(alpha = 0.10f)))
                    HeroMetric(label = "主题", value = themeName, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    @Composable
    private fun HeroMetric(label: String, value: String, modifier: Modifier = Modifier) {
        val typography = LocalBlinkTypography.current
        Column(
            modifier = modifier.padding(horizontal = BlinkDimens.Space12),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                color = BlinkColors.TextSecondary,
                style = typography.caption
            )
            Text(
                text = value,
                color = BlinkColors.TextPrimary,
                style = typography.sub.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = BlinkDimens.Space2)
            )
        }
    }

    /** 外观设置主推卡片：渐变底 + 迷你主题预览 */
    @Composable
    private fun AppearanceFeatureCard(
        pack: BlinkThemePack,
        accentName: String,
        fontScaleName: String,
        onClick: () -> Unit
    ) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        val shape = RoundedCornerShape(24.dp)
        val gradient = theme.accentGradient
        val accent = gradient.getOrElse(0) { theme.accent }
        val accent2 = gradient.getOrElse(2) { BlinkColors.BrandSecondary }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            accent2.copy(alpha = 0.34f),
                            accent.copy(alpha = 0.20f),
                            BlinkColors.Card.copy(alpha = 0.94f)
                        )
                    )
                )
                .border(1.dp, accent.copy(alpha = 0.34f), shape)
                .clickable(onClick = onClick)
                .padding(BlinkDimens.Space16)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent)
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_filter_color),
                        contentDescription = null,
                        tint = BlinkColors.OnBrand,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(BlinkDimens.Space12))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "外观设置",
                            color = BlinkColors.TextPrimary,
                            style = typography.body.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                        Box(
                            modifier = Modifier
                                .clip(BlinkShapes.Capsule)
                                .background(Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "美化中心",
                                color = Color.White,
                                style = typography.caption.copy(fontWeight = FontWeight.Medium)
                            )
                        }
                    }
                    Text(
                        text = "${pack.name} · $accentName · 字号 $fontScaleName",
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                    Text(
                        text = "主题 / 品牌色 / 壁纸 / 模糊与动效",
                        color = BlinkColors.TextTertiary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                // 迷你主题预览
                Box(
                    modifier = Modifier
                        .size(width = 46.dp, height = 60.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.verticalGradient(pack.colors))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                        .padding(6.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 20.dp, height = 3.dp)
                                .clip(BlinkShapes.Capsule)
                                .background(accent)
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(BlinkShapes.Capsule)
                                    .background(accent)
                            )
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(BlinkShapes.Capsule)
                                    .background(accent2.copy(alpha = 0.9f))
                            )
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(BlinkShapes.Capsule)
                                    .background(Color.White.copy(alpha = 0.22f))
                            )
                        }
                    }
                }
            }
        }
    }

    /** 配置管理入口卡片 */
    @Composable
    private fun ConfigEntryCard(api: String, onClick: () -> Unit) {
        val theme = LocalBlinkTheme.current
        val typography = LocalBlinkTypography.current
        val shape = RoundedCornerShape(20.dp)
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = shape
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = BlinkDimens.Space16, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(BlinkComponent.TouchTarget)
                        .clip(RoundedCornerShape(14.dp))
                        .background(theme.accent.copy(alpha = BlinkDimens.TagAlpha))
                        .border(1.dp, theme.accent.copy(alpha = 0.22f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_setting),
                        contentDescription = null,
                        tint = theme.accent,
                        modifier = Modifier.size(BlinkComponent.IconGlyph)
                    )
                }
                Spacer(modifier = Modifier.width(BlinkDimens.Space12))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "配置管理",
                        color = BlinkColors.TextPrimary,
                        style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = api,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = BlinkDimens.Space2)
                    )
                }
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                Box(
                    modifier = Modifier
                        .clip(BlinkShapes.Capsule)
                        .background(theme.accent.copy(alpha = BlinkDimens.TagAlpha))
                        .padding(horizontal = BlinkDimens.Space12, vertical = BlinkDimens.Space4)
                ) {
                    Text(
                        text = "管理",
                        color = theme.accent,
                        style = typography.caption.copy(fontWeight = FontWeight.Medium)
                    )
                }
                Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                EntryArrow(theme.accent)
            }
        }
    }

    /** 功能网格卡片：彩色渐变描边 + 图标块 + 角标序号 */
    @Composable
    private fun GridEntry(
        iconRes: Int,
        title: String,
        subtitle: String,
        badge: String = "",
        tone: Color = LocalBlinkTheme.current.accent,
        wide: Boolean = false,
        onClick: () -> Unit
    ) {
        val typography = LocalBlinkTypography.current
        val shape = RoundedCornerShape(22.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (wide) 104.dp else 132.dp)
                .clip(shape)
                .background(BlinkColors.Glass)
                .background(
                    Brush.linearGradient(
                        colors = listOf(tone.copy(alpha = 0.22f), tone.copy(alpha = 0.03f), Color.Transparent)
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(tone.copy(alpha = 0.38f), Color.White.copy(alpha = 0.05f))
                    ),
                    shape = shape
                )
                .clickable(onClick = onClick)
                .padding(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(78.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 26.dp, y = (-30).dp)
                    .clip(BlinkShapes.Capsule)
                    .background(tone.copy(alpha = 0.10f))
            )
            if (wide) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EntryIconTile(iconRes, tone)
                    Spacer(modifier = Modifier.width(BlinkDimens.Space12))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = BlinkColors.TextPrimary,
                            style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            color = BlinkColors.TextSecondary,
                            style = typography.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = BlinkDimens.Space2)
                        )
                    }
                    if (badge.isNotEmpty()) {
                        Text(
                            text = badge,
                            color = tone.copy(alpha = 0.55f),
                            style = typography.caption.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.width(BlinkDimens.Space8))
                    }
                    EntryArrow(tone)
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EntryIconTile(iconRes, tone)
                        Spacer(modifier = Modifier.weight(1f))
                        if (badge.isNotEmpty()) {
                            Text(
                                text = badge,
                                color = tone.copy(alpha = 0.55f),
                                style = typography.caption.copy(fontWeight = FontWeight.Bold)
                            )
                            Spacer(modifier = Modifier.width(BlinkDimens.Space4))
                        }
                        EntryArrow(tone)
                    }
                    Spacer(modifier = Modifier.height(BlinkDimens.Space12))
                    Text(
                        text = title,
                        color = BlinkColors.TextPrimary,
                        style = typography.body.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        color = BlinkColors.TextSecondary,
                        style = typography.caption,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = BlinkDimens.Space2)
                    )
                }
            }
        }
    }

    @Composable
    private fun EntryIconTile(iconRes: Int, tone: Color) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tone.copy(alpha = 0.20f))
                .border(1.dp, tone.copy(alpha = 0.26f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = tone,
                modifier = Modifier.size(20.dp)
            )
        }
    }

    @Composable
    private fun EntryArrow(tone: Color) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(BlinkShapes.Capsule)
                .background(Color.White.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.icon_chevron_down),
                contentDescription = null,
                tint = tone,
                modifier = Modifier
                    .size(12.dp)
                    .rotate(-90f)
            )
        }
    }

    /** 二级设置页骨架：顶部返回 + 标题/副标题，下方内容 */
    @Composable
    private fun SettingsPage(
        title: String,
        subtitle: String = "",
        content: @Composable ColumnScope.() -> Unit
    ) {
        val typography = LocalBlinkTypography.current
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = BlinkDimens.PageHorizontal,
                        end = BlinkDimens.PageHorizontal,
                        top = BlinkDimens.Space16,
                        bottom = BlinkDimens.Space8
                    )
            ) {
                Box(
                    modifier = Modifier
                        .size(BlinkComponent.TouchTarget)
                        .clip(BlinkShapes.Capsule)
                        .background(BlinkColors.Glass)
                        .clickable { subPage = PAGE_HOME },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "‹",
                        color = BlinkColors.TextPrimary,
                        fontSize = 22.sp
                    )
                }
                Spacer(modifier = Modifier.width(BlinkDimens.Space12))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = BlinkColors.TextPrimary,
                        style = typography.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            color = BlinkColors.TextTertiary,
                            style = typography.caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            content()
        }
    }

    /** 二级页内的小分组标题 */
    @Composable
    private fun SettingsGroupLabel(text: String) {
        Text(
            text = text,
            color = BlinkColors.TextTertiary,
            style = LocalBlinkTypography.current.caption.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.padding(
                start = BlinkDimens.Space4,
                top = BlinkDimens.Space8
            )
        )
    }

    @Composable
    private fun ColumnScope.SettingsList(content: LazyListScope.() -> Unit) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = BlinkDimens.PageHorizontal),
            contentPadding = PaddingValues(bottom = BlinkComponent.DockHeight + BlinkDimens.Space24),
            verticalArrangement = Arrangement.spacedBy(BlinkDimens.Space8),
            content = content
        )
    }

    private fun getVersionName(): String {
        return try {
            packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        } catch (th: Throwable) {
            ""
        }
    }

    private fun getAccentName(index: Int): String {
        if (BlinkAccents.isCustom(index)) {
            return if (UiPrefs.shared.customAccentHex.isNotEmpty()) {
                "#${UiPrefs.shared.customAccentHex}"
            } else {
                "自定义"
            }
        }
        return BlinkAccents.of(index).name
    }

    private fun showUiOption(tip: String, options: List<String>, current: Int, onPick: (Int) -> Unit) {
        val indexes = ArrayList<Int>()
        options.indices.forEach { indexes.add(it) }
        val dialog = SelectDialog<Int>(this)
        dialog.setTip(tip)
        dialog.setAdapter(object : SelectDialogAdapter.SelectDialogInterface<Int> {
            override fun click(value: Int, pos: Int) {
                onPick(pos)
            }

            override fun getDisplay(value: Int): String = options.getOrElse(value) { "" }
        }, intDiff, indexes, current.coerceIn(0, (options.size - 1).coerceAtLeast(0)))
        dialog.show()
    }

    @Composable
    private fun SettingCard(content: @Composable ColumnScope.() -> Unit) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = BlinkShapes.Dialog
        ) {
            Column(content = content)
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
        m3u8Purify = !Hawk.get(HawkConfig.M3U8_PURIFY, true)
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

    private fun toggleIntroOutroSkip() {
        introOutroSkip = !Hawk.get(HawkConfig.INTRO_OUTRO_SKIP, true)
        Hawk.put(HawkConfig.INTRO_OUTRO_SKIP, introOutroSkip)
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
        dialog.setColumns(2)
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
                ijkCodec = value.name ?: ""
            }

            override fun getDisplay(value: IJKCode): String = value.name ?: ""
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
        val types = arrayListOf<Int>()
        for (i in 0 until HistoryHelper.getHistoryOptionCount()) {
            types.add(i)
        }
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

    private fun checkAppUpdate() {
        toast("正在检查更新…")
        AppUpdate.check(this) { result ->
            when (result) {
                is AppUpdate.Result.NewVersion -> UpdateDialog(this, result.info).show()
                AppUpdate.Result.Latest -> toast("已是最新版本 v${AppUpdate.currentVersionName(this)}")
                is AppUpdate.Result.Failed -> toast("检查更新失败：${result.message}")
            }
        }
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
        if (subPage != PAGE_HOME) {
            subPage = PAGE_HOME
            return
        }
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
}

private val BG_MODE_NAMES = listOf("主题背景", "自定义壁纸")
private val HOME_LAYOUT_NAMES = listOf("Hero 大图", "纯网格", "多行推荐")
private val DENSITY_NAMES = listOf("标准 3 列", "大卡 2 列", "紧凑 4 列")
private val FONT_SCALE_NAMES = listOf("小 0.9x", "标准 1.0x", "大 1.1x")
private val MOTION_NAMES = listOf("完整", "精简", "关闭")

