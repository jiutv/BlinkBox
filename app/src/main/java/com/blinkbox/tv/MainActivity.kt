package com.blinkbox.tv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.blinkbox.tv.ui.BlinkBoxRoot
import com.blinkbox.tv.ui.theme.BlinkBoxTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val app = application as BlinkBoxApp
        setContent {
            val settings by app.repository.settings.collectAsState(initial = com.blinkbox.tv.model.AppSettings())
            BlinkBoxTheme(accentIndex = settings.accentIndex) {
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
            }
        }
    }
}
