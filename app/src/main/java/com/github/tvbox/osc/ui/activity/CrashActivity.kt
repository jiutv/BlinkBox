package com.github.tvbox.osc.ui.activity

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.github.tvbox.osc.util.CrashHandler
import kotlin.system.exitProcess

/**
 * 崩溃信息页（独立进程展示）：说明崩溃原因、出错位置与完整堆栈，可复制/重启。
 *
 * 这里刻意不继承任何业务基类、不使用 Compose / AutoSize / Hawk / LoadSir：
 * 崩溃时 App 的业务初始化可能本就不可用，页面必须在“零依赖”状态下也能显示出来。
 */
class CrashActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_REPORT = "crash_report"
        private val COLOR_BG = 0xFFF8EDE6.toInt()
        private val COLOR_CARD = 0xFFFFF9F5.toInt()
        private val COLOR_LOG_BG = 0xFFFFF3EA.toInt()
    }

    private var report: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 崩溃页也显示上下系统栏，并与页面深色背景保持一致
        try {
            window.statusBarColor = COLOR_BG
            window.navigationBarColor = COLOR_BG
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                var ui = window.decorView.systemUiVisibility
                ui = ui or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ui = ui or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
                window.decorView.systemUiVisibility = ui
            }
        } catch (_: Throwable) {
        }
        report = intent?.getStringExtra(EXTRA_REPORT)
            ?.takeIf { it.isNotBlank() }
            ?: CrashHandler.latestReport(this)
            ?: "未找到崩溃日志"
        CrashHandler.clearPending(this)
        setContentView(buildContentView())
    }

    private fun buildContentView(): ScrollView {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_BG)
            setPadding(dp(16), dp(20), dp(16), dp(16))
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backButton = textView("‹", 26f, 0xFF2A1E26.toInt(), false).apply {
            gravity = Gravity.CENTER
            minWidth = dp(40)
            minHeight = dp(40)
            setOnClickListener { finish() }
        }
        titleRow.addView(backButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        titleRow.addView(textView("应用崩溃了", 22f, 0xFFE5484D.toInt(), true).apply {
            setPadding(dp(6), 0, 0, 0)
        })
        root.addView(titleRow)
        root.addView(textView("下面是导致崩溃的具体原因与代码位置", 12f, 0xFF6C5862.toInt(), false).apply {
            setPadding(0, dp(4), 0, dp(12))
        })

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_CARD)
            setPadding(dp(14), dp(12), dp(14), dp(6))
        }
        card.addView(labelLine("崩溃位置", field("崩溃位置"), 0xFF8B5CF6.toInt()))
        card.addView(labelLine("异常类型", field("异常类型"), 0xFFE5484D.toInt()))
        card.addView(labelLine("异常消息", field("异常消息"), 0xFF2A1E26.toInt()))
        root.addView(card)

        root.addView(textView("完整日志", 14f, 0xFF2A1E26.toInt(), true).apply {
            setPadding(0, dp(16), 0, dp(8))
        })

        val logView = TextView(this).apply {
            text = report
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(0xFF4A3A44.toInt())
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setBackgroundColor(COLOR_LOG_BG)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        root.addView(logView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        buttons.addView(button("复制日志") { copyReport() })
        buttons.addView(button("退出") { quitApp() })
        buttons.addView(button("重新启动") { restartApp() })
        root.addView(buttons)

        return ScrollView(this).apply {
            setBackgroundColor(COLOR_BG)
            isFillViewport = true
            addView(root)
        }
    }

    private fun textView(text: String, sizeSp: Float, color: Int, bold: Boolean): TextView {
        return TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun labelLine(label: String, value: String, valueColor: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(textView(label, 11f, 0xFF9B8790.toInt(), false))
            addView(textView(value.ifEmpty { "-" }, 13f, valueColor, true).apply {
                setPadding(0, dp(2), 0, dp(8))
                setTextIsSelectable(true)
            })
        }
    }

    private fun button(text: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun field(key: String): String {
        return report.lineSequence()
            .firstOrNull { it.startsWith("$key:") }
            ?.substringAfter("$key:")
            ?.trim()
            ?: "-"
    }

    private fun copyReport() {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        manager.setPrimaryClip(ClipData.newPlainText("crash", report))
        Toast.makeText(this, "日志已复制", Toast.LENGTH_SHORT).show()
    }

    private fun restartApp() {
        startActivity(
            Intent(this, HomeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        )
        finish()
        killCrashProcess()
    }

    private fun quitApp() {
        finishAffinity()
        killCrashProcess()
    }

    private fun killCrashProcess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            finishAndRemoveTask()
        }
        Process.killProcess(Process.myPid())
        exitProcess(0)
    }
}
