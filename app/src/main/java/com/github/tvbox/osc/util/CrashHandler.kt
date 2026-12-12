package com.github.tvbox.osc.util

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import com.github.tvbox.osc.ui.activity.CrashActivity
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.system.exitProcess

/**
 * 全局未捕获异常处理：记录崩溃原因与堆栈，并跳转 [CrashActivity] 展示错误位置。
 *
 * 崩溃页运行在独立进程（AndroidManifest 中 `android:process=":crash"`），
 * 因此这里可以先启动页面、再结束主进程，保证页面能被系统正常拉起。
 */
object CrashHandler : Thread.UncaughtExceptionHandler {

    private const val CRASH_DIR = "crash"
    private const val MAX_STACK = 20000

    private var appContext: Context? = null
    private var defaultHandler: Thread.UncaughtExceptionHandler? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        if (defaultHandler == null) {
            defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        }
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        val context = appContext
        if (context == null) {
            defaultHandler?.uncaughtException(thread, throwable)
            return
        }
        val report = buildReport(context, thread, throwable)
        runCatching { saveReport(context, report) }
        runCatching {
            context.startActivity(
                Intent(context, CrashActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK
                            or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    )
                    putExtra(CrashActivity.EXTRA_REPORT, report)
                }
            )
        }
        // 给系统留一点时间拉起崩溃页所在进程，随后结束当前进程
        runCatching { Thread.sleep(800) }
        runCatching { Process.killProcess(Process.myPid()) }
        exitProcess(10)
    }

    private fun buildReport(context: Context, thread: Thread, throwable: Throwable): String {
        val builder = StringBuilder()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
        builder.appendLine("崩溃时间: $time")
        builder.appendLine("线程: ${thread.name}")
        builder.appendLine("异常类型: ${throwable.javaClass.name}")
        builder.appendLine("异常消息: ${throwable.message ?: "(无)"}")
        builder.appendLine("崩溃位置: ${locate(throwable)}")
        builder.appendLine()
        builder.appendLine("===== 设备信息 =====")
        builder.appendLine("系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        builder.appendLine("厂商/型号: ${Build.BRAND} ${Build.MODEL}")
        builder.appendLine("CPU: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        builder.appendLine("应用: ${packageName(context)} ${versionName(context)} (${versionCode(context)})")
        builder.appendLine()
        builder.appendLine("===== 堆栈 =====")
        builder.append(fullStackTrace(throwable))
        return builder.toString()
    }

    /** 找到第一处业务代码栈帧，作为崩溃位置 */
    fun locate(throwable: Throwable): String {
        val frames = throwable.stackTrace
        val frame = frames.firstOrNull { it.className.startsWith(APP_PACKAGE) }
            ?: frames.firstOrNull()
            ?: return "(未知)"
        return "${frame.className}.${frame.methodName}(${frame.fileName}:${frame.lineNumber})"
    }

    fun fullStackTrace(throwable: Throwable): String {
        val writer = StringWriter()
        PrintWriter(writer).use { throwable.printStackTrace(it) }
        val text = writer.toString()
        return if (text.length > MAX_STACK) text.substring(0, MAX_STACK) + "\n...(已截断)" else text
    }

    private fun saveReport(context: Context, report: String): File? {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(root, CRASH_DIR)
        if (!dir.exists()) dir.mkdirs()
        val name = "crash-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())}.log"
        val file = File(dir, name)
        file.writeText(report)
        return file
    }

    /** 最近一次崩溃日志（崩溃页在未收到 Intent 时兜底读取） */
    fun latestReport(context: Context): String? {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(root, CRASH_DIR)
        val file = dir.listFiles()?.filter { it.isFile }?.maxByOrNull { it.lastModified() } ?: return null
        return runCatching { file.readText() }.getOrNull()
    }

    private fun packageName(context: Context): String = context.packageName

    private fun versionName(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName ?: "-"
    }.getOrDefault("-")

    private fun versionCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }.getOrDefault(0L)

    private const val APP_PACKAGE = "com.github.tvbox.osc"
}
