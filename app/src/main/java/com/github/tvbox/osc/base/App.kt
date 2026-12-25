package com.github.tvbox.osc.base

import android.app.Activity
import androidx.multidex.MultiDexApplication

import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.callback.EmptyCallback
import com.github.tvbox.osc.callback.LoadingCallback
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.util.AppManager
import com.github.tvbox.osc.util.CrashHandler
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.LOG
import com.github.tvbox.osc.util.OkGoHelper
import com.kingja.loadsir.core.LoadSir
import com.orhanobut.hawk.Hawk
import com.p2p.P2PClass
import com.github.catvod.crawler.JsLoader

import me.jessyan.autosize.AutoSizeConfig
import me.jessyan.autosize.unit.Subunits

/**
 * @author pj567
 * @date :2020/12/17
 * @description:
 */
open class App : MultiDexApplication() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        // 最早安装全局崩溃捕获：之后任何初始化或页面异常都能被记录并展示崩溃位置
        CrashHandler.init(this)
        if (CrashHandler.isCrashProcess(this)) {
            // 崩溃信息页运行在独立进程，跳过耗时的业务初始化
            return
        }
        initParams()
        // OKGo
        OkGoHelper.init() // 台标获取
        // 初始化Web服务器
        ControlManager.init(this)
        // 初始化数据库
        AppDataManager.init()
        LoadSir.beginBuilder()
            .addCallback(EmptyCallback())
            .addCallback(LoadingCallback())
            .commit()
        AutoSizeConfig.getInstance().setCustomFragment(true).getUnitsManager()
            .setSupportDP(false)
            .setSupportSP(false)
            .setSupportSubunits(Subunits.MM)
        // IJK 原生库改为 IJK 播放器启用时加载（PlayerHelper.updateCfg / SettingActivity），避免拖慢启动
        // 播放器缓存清理放到后台线程，避免拖慢冷启动到首页的时间
        Thread {
            try {
                FileUtils.cleanPlayerCache()
            } catch (_: Throwable) {
            }
        }.apply { isDaemon = true }.start()
        // EpgUtil 与 QuickJS 改为首次使用时懒加载，减少启动阻塞
    }

    private fun initParams() {
        // Hawk
        Hawk.init(this).build()
        Hawk.put(HawkConfig.DEBUG_OPEN, false)
        Hawk.put(HawkConfig.PLAYER_IS_LIVE, false)
        if (!Hawk.contains(HawkConfig.PLAY_TYPE)) {
            Hawk.put(HawkConfig.PLAY_TYPE, 2)
        } else if (Hawk.get(HawkConfig.PLAY_TYPE, 2) == 0) {
            Hawk.put(HawkConfig.PLAY_TYPE, 2)
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        JsLoader.destroy()
    }

    private var vodInfo: VodInfo? = null

    open fun setVodInfo(vodinfo: VodInfo?) {
        this.vodInfo = vodinfo
    }

    open fun getVodInfo(): VodInfo? {
        return this.vodInfo
    }

    open fun getCurrentActivity(): Activity? {
        return AppManager.getInstance().currentActivity()
    }

    open fun setDashData(data: String?) {
        dashData = data
    }

    open fun getDashData(): String? {
        return dashData
    }

    companion object {
        @JvmField
        var burl: String = nullValue()

        @JvmStatic
        fun getInstance(): App = instance ?: nullValue()

        @JvmStatic
        fun getp2p(): P2PClass {
            try {
                if (p == null) {
                    p = P2PClass(FileUtils.getExternalCachePath())
                }
                return p ?: nullValue()
            } catch (e: Exception) {
                LOG.e(e.toString())
                return nullValue()
            }
        }

        // 保持 Java 平台类型的可空行为，同时让现有 Kotlin 调用无需空安全改造
        @Suppress("UNCHECKED_CAST")
        private fun <T> nullValue(): T = null as T

        private var instance: App? = null
        private var p: P2PClass? = null
        private var dashData: String? = null
    }
}
