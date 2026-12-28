package com.github.tvbox.osc.ui.component

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.activity.DramaActivity
import com.github.tvbox.osc.ui.activity.HomeActivity
import com.github.tvbox.osc.ui.activity.LivePlayActivity
import com.github.tvbox.osc.ui.activity.MusicActivity
import com.github.tvbox.osc.ui.activity.MusicPlayActivity
import com.github.tvbox.osc.ui.activity.RecordActivity
import com.github.tvbox.osc.ui.activity.SettingActivity
import com.github.tvbox.osc.ui.activity.TransferActivity
import com.github.tvbox.osc.util.MusicLibraryStore
import com.github.tvbox.osc.util.MusicQueueStore
import com.github.tvbox.osc.util.ScreenUtils

/** 主页面底部导航：首页 / 短剧 / 直播 / 记录 / 音乐 / 我的 /（TV 传输） */
object MainNav {
    const val KEY_HOME = "home"
    const val KEY_DRAMA = "drama"
    const val KEY_LIVE = "live"
    const val KEY_RECORD = "record"
    const val KEY_MUSIC = "music"
    const val KEY_SETTING = "setting"
    const val KEY_TRANSFER = "transfer"

    fun items(context: Context): List<HomeAction> {
        val actions = ArrayList<HomeAction>()
        actions.add(HomeAction(KEY_HOME, "首页", R.drawable.icon_home))
        actions.add(HomeAction(KEY_DRAMA, "短剧", R.drawable.icon_drama))
        actions.add(HomeAction(KEY_LIVE, "直播", R.drawable.icon_live))
        actions.add(HomeAction(KEY_RECORD, "记录", R.drawable.icon_collect))
        actions.add(HomeAction(KEY_MUSIC, "音乐", R.drawable.ic_music_note))
        actions.add(HomeAction(KEY_SETTING, "我的", R.drawable.ic_person))
        if (ScreenUtils.isTv(context)) {
            actions.add(HomeAction(KEY_TRANSFER, "传输", R.drawable.icon_transfer))
        }
        return actions
    }

    /**
     * 主页面间跳转：
     * 回首页用 CLEAR_TOP|SINGLE_TOP 清掉中间页；从二级页去其他主页面时先压栈再结束自己，
     * 保证返回栈始终是「首页 → 当前页」。首页本身不结束自己。
     */
    fun navigate(activity: Activity, key: String, currentKey: String) {
        if (key == currentKey) return
        val intent = intentOf(activity, key) ?: return
        if (key == KEY_HOME) {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            activity.startActivity(intent)
            if (currentKey != KEY_HOME) activity.finish()
            return
        }
        activity.startActivity(intent)
        if (currentKey != KEY_HOME) activity.finish()
    }

    private fun intentOf(context: Context, key: String): Intent? {
        if (key == KEY_MUSIC) {
            // 进入音乐模块直接进播放器界面；没有队列时用收藏兜底，收藏也为空才回音乐库
            val queue = MusicQueueStore.load()?.takeIf { it.songs.isNotEmpty() }
            if (queue != null) return MusicPlayActivity.createIntent(context, queue)
            val favs = MusicLibraryStore.favorites().filter { it.url.isNotBlank() }
            if (favs.isNotEmpty()) {
                return MusicPlayActivity.createIntent(
                    context,
                    MusicQueueStore.snapshotFor(
                        vodId = "music_fav",
                        queueName = "我的收藏",
                        artwork = favs.firstOrNull()?.artwork.orEmpty(),
                        songs = favs,
                        startIndex = 0
                    )
                )
            }
            return Intent(context, MusicActivity::class.java)
        }
        val target = when (key) {
            KEY_HOME -> HomeActivity::class.java
            KEY_DRAMA -> DramaActivity::class.java
            KEY_LIVE -> LivePlayActivity::class.java
            KEY_RECORD -> RecordActivity::class.java
            KEY_SETTING -> SettingActivity::class.java
            KEY_TRANSFER -> TransferActivity::class.java
            else -> return null
        }
        return Intent(context, target)
    }
}
