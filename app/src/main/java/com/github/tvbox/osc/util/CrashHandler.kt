package com.github.tvbox.osc.util

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.os.Process
import android.util.Log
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
 * 且自身不依赖任何业务初始化，避免“崩溃页自己崩了导致看不到日志”。
 *
 * 另外崩溃报告会写入 `files/crash/pending.txt`，下次启动时由首页兜底展示，
 * 即使崩溃瞬间页面没能拉起，重新打开 App 也能看到上次崩溃原因。
 */
object CrashHandler : Thread.UncaughtExceptionHandler {

    private const val TAG = "CrashHandler"
    private const val CRASH_DIR = "crash"
    private const val PENDING_FILE = "pending.txt"
    private const val MAX_STACK = 20000
    private const val APP_PACKAGE = "com.github.tvbox.osc"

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
        // 第三方 Spider JAR 常用 Activity 上下文弹窗，并在延迟消息里 dismiss。
        // 页面销毁后 DecorView 已从 WindowManager 移除，dismiss 会抛
        // "not attached to window manager"；此时业务状态正常，只需恢复主线程消息循环。
        if (isIgnorableWindowDetach(throwable) && isMainThread(thread) && escapedMainLooper(throwable)) {
            Log.w(TAG, "忽略第三方弹窗窗口脱离异常: ${throwable.message}")
            keepMainLoopAlive()
            return
        }
        handleFatal(thread, throwable)
    }

    private fun handleFatal(thread: Thread, throwable: Throwable) {
        val context = appContext
        if (context == null || isCrashProcess(context)) {
            // 崩溃页自己再崩溃时交回系统处理，避免无限递归
            defaultHandler?.uncaughtException(thread, throwable)
            return
        }
        val report = buildReport(context, thread, throwable)
        Log.e(TAG, report)
        runCatching { saveReport(context, report) }
        runCatching { pendingFile(context).writeText(report) }
        val launched = runCatching {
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
        }.isSuccess
        if (launched) {
            // 给系统留一点时间拉起崩溃页所在进程，随后结束当前进程
            runCatching { Thread.sleep(1200) }
        }
        runCatching { Process.killProcess(Process.myPid()) }
        exitProcess(10)
    }

    /** View 已从 WindowManager 移除后再调用 Dialog.dismiss / removeView 的无害异常 */
    private fun isIgnorableWindowDetach(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 6) {
            if (current is IllegalArgumentException) {
                val message = current.message.orEmpty()
                if (message.contains("not attached to window manager", ignoreCase = true)) {
                    return true
                }
            }
            current = current.cause
            depth++
        }
        return false
    }

    private fun isMainThread(thread: Thread): Boolean {
        return try {
            val mainLooper = Looper.getMainLooper()
            mainLooper != null && mainLooper.thread === thread && Looper.myLooper() === mainLooper
        } catch (_: Throwable) {
            false
        }
    }

    /** 异常是否是从主线程消息循环（Handler.dispatchMessage → Looper.loop）逃出的 */
    private fun escapedMainLooper(throwable: Throwable): Boolean {
        return try {
            throwable.stackTrace.any { frame ->
                frame.className == "android.os.Looper" &&
                    (frame.methodName == "loop" || frame.methodName == "loopOnce")
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * 异常已经让 Looper.loop() 退出；重新进入主线程消息循环，让应用继续响应。
     * 后续再出现同类无害异常继续忽略，其他异常仍按正常崩溃流程处理。
     */
    private fun keepMainLoopAlive() {
        while (true) {
            try {
                Looper.loop()
                // 只有主线程消息队列退出时才会返回，无法恢复
                return
            } catch (th: Throwable) {
                if (isIgnorableWindowDetach(th)) {
                    Log.w(TAG, "忽略第三方弹窗窗口脱离异常: ${th.message}")
                    continue
                }
                handleFatal(Thread.currentThread(), th)
                return
            }
        }
    }

    /** 取出上次崩溃的报告（读取后即删除，避免每次启动都弹） */
    fun consumePendingReport(context: Context): String? {
        val file = pendingFile(context)
        if (!file.exists()) return null
        val text = runCatching { file.readText() }.getOrNull()
        runCatching { file.delete() }
        return text?.takeIf { it.isNotBlank() }
    }

    /** 崩溃页已展示，清掉待展示标记 */
    fun clearPending(context: Context) {
        runCatching { pendingFile(context).delete() }
    }

    /** 最近一次崩溃日志（崩溃页在未收到 Intent 时兜底读取） */
    fun latestReport(context: Context): String? {
        val roots = listOfNotNull(runCatching { context.getExternalFilesDir(null) }.getOrNull(), context.filesDir)
        for (root in roots) {
            val dir = File(root, CRASH_DIR)
            val file = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".log") }
                ?.maxByOrNull { it.lastModified() } ?: continue
            return runCatching { file.readText() }.getOrNull()
        }
        val pending = pendingFile(context)
        if (pending.exists()) {
            return runCatching { pending.readText() }.getOrNull()
        }
        return null
    }

    /** 当前是否运行在崩溃页所在进程（:crash） */
    fun isCrashProcess(context: Context): Boolean {
        val name = currentProcessName(context) ?: return false
        return name.endsWith(":crash")
    }

    private fun currentProcessName(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { Application.getProcessName() }.getOrNull()?.let { return it }
        }
        val cmdline = runCatching {
            File("/proc/self/cmdline").readText().trim('\u0000', '\n')
        }.getOrNull()
        if (!cmdline.isNullOrEmpty()) return cmdline
        val pid = Process.myPid()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return manager?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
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
        builder.appendLine("应用: ${context.packageName} ${versionName(context)} (${versionCode(context)})")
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

    private fun pendingFile(context: Context): File {
        val dir = File(context.filesDir, CRASH_DIR)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, PENDING_FILE)
    }

    private fun saveReport(context: Context, report: String): File? {
        val name = "crash-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())}.log"
        // 内部目录一定可写，作为主副本
        val internalDir = File(context.filesDir, CRASH_DIR)
        if (!internalDir.exists()) internalDir.mkdirs()
        val internalFile = File(internalDir, name)
        runCatching { internalFile.writeText(report) }
        // 外部目录方便用户导出
        runCatching {
            val root = context.getExternalFilesDir(null) ?: return@runCatching
            val dir = File(root, CRASH_DIR)
            if (!dir.exists()) dir.mkdirs()
            File(dir, name).writeText(report)
        }
        pruneOldReports(internalDir)
        return internalFile
    }

    private fun pruneOldReports(dir: File) {
        runCatching {
            dir.listFiles()?.filter { it.isFile && it.name.endsWith(".log") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(20)
                ?.forEach { it.delete() }
        }
    }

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
}
