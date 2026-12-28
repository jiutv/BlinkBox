package com.github.tvbox.osc.ui.activity

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.player.PlayerOrientation
import com.github.tvbox.osc.ui.component.MusicMeta
import com.github.tvbox.osc.ui.component.MusicPlayerOverlay
import com.github.tvbox.osc.ui.fragment.PlayFragment
import com.github.tvbox.osc.ui.theme.TvBoxTheme
import com.github.tvbox.osc.util.MusicLibraryStore
import com.github.tvbox.osc.util.MusicQueueStore

/**
 * 音乐播放页宿主：承载 PlayFragment，支持从音乐库 / 歌单 / 上次队列起播与恢复。
 */
class MusicPlayActivity : BaseActivity() {

    companion object {
        private const val EXTRA_SNAPSHOT = "music_snapshot"

        fun createIntent(context: Context, snapshot: MusicQueueStore.Snapshot): Intent {
            val intent = Intent(context, MusicPlayActivity::class.java)
            intent.putExtra(EXTRA_SNAPSHOT, MusicQueueStore.encode(snapshot))
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return intent
        }

        fun start(context: Context, snapshot: MusicQueueStore.Snapshot) {
            context.startActivity(createIntent(context, snapshot))
        }
    }

    private var playerFragment: PlayFragment? = null

    override fun getLayoutResID(): Int = R.layout.activity_music_play

    /** 音乐播放页全屏渐变铺到系统栏下方，由 MusicPlayerOverlay 自行避开状态栏/导航栏 */
    override fun useTransparentSystemBars(): Boolean = true

    override fun init() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // 没有播放队列时用收藏兜底，保证从底部导航进入音乐模块看到的是播放器界面
        val snapshot = (intent?.getStringExtra(EXTRA_SNAPSHOT)?.let { MusicQueueStore.decode(it) }
            ?: MusicQueueStore.load())
            ?.takeIf { it.songs.isNotEmpty() }
            ?: run {
                val favs = MusicLibraryStore.favorites().filter { it.url.isNotBlank() }
                if (favs.isEmpty()) {
                    // 没有任何可播歌曲时也展示播放器界面，通过右上角设置面板搜索或导入音源
                    showEmptyPlayer()
                    return
                }
                MusicQueueStore.snapshotFor(
                    vodId = "music_fav",
                    queueName = "我的收藏",
                    artwork = favs.firstOrNull()?.artwork.orEmpty(),
                    songs = favs,
                    startIndex = 0
                )
            }
        val fragment = ensurePlayFragment()
        if (fragment == null) {
            finish()
            return
        }
        val info = MusicQueueStore.buildVodInfo(snapshot)
        App.getInstance().setVodInfo(info)
        fragment.setExternalMusicQueue(snapshot.songs)
        fragment.setForceMusicOverlay(true)
        fragment.applyMusicQueueOptions(snapshot.repeatMode, snapshot.shuffle)
        fragment.setData(Bundle().apply { putString("sourceKey", info.sourceKey) })
    }

    /** 无歌曲时展示空白播放器界面（仅 UI，播放器回调为空操作；设置面板里选歌后再起播） */
    private fun showEmptyPlayer() {
        val container = findViewById<ViewGroup>(R.id.music_player_container) ?: return
        val composeView = androidx.compose.ui.platform.ComposeView(this)
        container.removeAllViews()
        container.addView(
            composeView,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        composeView.setContent {
            TvBoxTheme {
                MusicPlayerOverlay(
                    videoViewProvider = { null },
                    metaProvider = {
                        MusicMeta(
                            title = "未在播放",
                            subtitle = "点右上角设置搜索或选择歌曲",
                            artwork = null,
                            tracks = emptyList(),
                            index = 0
                        )
                    },
                    repeatMode = 1,
                    shuffle = false,
                    onCycleRepeat = {},
                    onToggleShuffle = {},
                    onTogglePlay = {},
                    onSeek = {},
                    onPrevious = {},
                    onNext = {},
                    onSelectTrack = {},
                    onPlayLibrary = { songs, index, queueName ->
                        val playable = songs.filter { it.url.isNotBlank() }
                        if (playable.isNotEmpty()) {
                            val target = songs.getOrNull(index)
                            val start = playable.indexOfFirst { it.id == target?.id }.takeIf { it >= 0 } ?: 0
                            val snapshot = MusicQueueStore.snapshotFor(
                                vodId = "music_player",
                                queueName = queueName.ifBlank { "音乐" },
                                artwork = playable.firstOrNull()?.artwork.orEmpty(),
                                songs = playable,
                                startIndex = start
                            )
                            startActivity(createIntent(this@MusicPlayActivity, snapshot))
                            finish()
                        }
                    },
                    onBack = { finish() }
                )
            }
        }
    }

    private fun ensurePlayFragment(): PlayFragment? {
        playerFragment?.let { return it }
        val container = findViewById<ViewGroup>(R.id.music_player_container) ?: return null
        val fragment = PlayFragment()
        playerFragment = fragment
        fragment.onPlayerBack = { finish() }
        fragment.onRotateRequested = { PlayerOrientation.rotate(this) }
        supportFragmentManager.beginTransaction()
            .add(container.id, fragment)
            .commitNowAllowingStateLoss()
        fragment.setPreviewMode(false)
        fragment.setAutoSwitchLineEnabled(false)
        return fragment
    }

    override fun onBackPressed() {
        if (playerFragment?.onBackPressed() == true) return
        super.onBackPressed()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (playerFragment?.dispatchKeyEvent(event) == true) return true
        return super.dispatchKeyEvent(event)
    }
}
