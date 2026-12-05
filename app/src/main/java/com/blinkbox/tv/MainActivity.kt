package com.blinkbox.tv

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.blinkbox.tv.data.WebParse
import com.blinkbox.tv.spider.SpiderClient
import com.blinkbox.tv.ui.BlinkBoxRoot
import com.blinkbox.tv.ui.SpiderDialogHost
import com.blinkbox.tv.ui.SpiderDialogLayer
import com.blinkbox.tv.ui.theme.BlinkBoxTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // 常驻 :spider 进程：本地代理服务（JS getProxy）要在播放期间持续可用
        runCatching {
            startService(Intent(this, com.blinkbox.tv.spider.SpiderService::class.java))
        }.onFailure {
            android.util.Log.w("BlinkBox", "启动 Spider 服务失败：${it.message}")
        }

        val app = application as BlinkBoxApp
        WebParse.attach(this)
        SpiderClient.dialogListener = SpiderDialogHost
        setContent {
            val settings by app.repository.settings.collectAsState(initial = com.blinkbox.tv.model.AppSettings())
            BlinkBoxTheme(settings = settings) {
                Box {
                    BlinkBoxRoot(
                        repository = app.repository,
                        api = app.api,
                        searchRepository = app.searchRepository,
                        configRepository = app.configRepository,
                        health = app.healthStore,
                        liveRepository = app.liveRepository,
                        playbackResolver = app.playbackResolver,
                        backupRepository = app.backupRepository,
                        spiderRepository = app.spiderRepository,
                    )
                    SpiderDialogLayer()
                }
            }
        }
    }

    override fun onDestroy() {
        WebParse.detach(this)
        if (SpiderClient.dialogListener === SpiderDialogHost) {
            SpiderClient.dialogListener = null
        }
        super.onDestroy()
    }
}
