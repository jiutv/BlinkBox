package com.github.tvbox.osc.player

import android.content.Context
import xyz.doikki.videoplayer.player.PlayerFactory

open class ExoMediaPlayerFactory : PlayerFactory<ExoPlayer>() {

    override fun createPlayer(context: Context): ExoPlayer {
        return ExoPlayer(context)
    }

    companion object {
        @JvmStatic
        fun create(): ExoMediaPlayerFactory {
            return ExoMediaPlayerFactory()
        }
    }
}
