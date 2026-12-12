package com.github.tvbox.osc.ui.activity

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.util.CrashHandler
import kotlin.system.exitProcess

/**
 * 崩溃信息页（独立进程展示）：说明崩溃原因、出错位置与完整堆栈，可复制/重启。
 */
class CrashActivity : ComposeActivity() {

    companion object {
        const val EXTRA_REPORT = "crash_report"
    }

    private var report by mutableStateOf("")
    private var type by mutableStateOf("")
    private var message by mutableStateOf("")
    private var location by mutableStateOf("")

    override fun init() {
        val text = intent?.getStringExtra(EXTRA_REPORT)
            ?: CrashHandler.latestReport(this)
            ?: "未找到崩溃日志"
        report = text
        type = field(text, "异常类型")
        message = field(text, "异常消息")
        location = field(text, "崩溃位置")
        super.init()
    }

    private fun field(text: String, key: String): String {
        return text.lineSequence()
            .firstOrNull { it.startsWith("$key:") }
            ?.substringAfter("$key:")
            ?.trim()
            ?: "-"
    }

    @Composable
    override fun Content() {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0E0F14))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    text = "应用崩溃了",
                    color = Color(0xFFFF5A6E),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "下面是导致崩溃的具体原因与代码位置",
                    color = Color(0x99FFFFFF),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1B1D26),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        LabelLine("崩溃位置", location, MaterialTheme.colorScheme.primary)
                        LabelLine("异常类型", type, Color(0xFFFFB4AB))
                        LabelLine("异常消息", message, Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "完整日志",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF15161C),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = 8.dp)
                ) {
                    val scroll = rememberScrollState()
                    Text(
                        text = report,
                        color = Color(0xCCFFFFFF),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll)
                            .padding(12.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { copyReport() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = "复制日志", fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = { quitApp() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = "退出", fontSize = 13.sp)
                    }
                    Button(
                        onClick = { restartApp() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = "重新启动", fontSize = 13.sp)
                    }
                }
            }
        }
    }

    @Composable
    private fun LabelLine(label: String, value: String, valueColor: Color) {
        Text(
            text = label,
            color = Color(0x88FFFFFF),
            fontSize = 11.sp
        )
        Text(
            text = value.ifEmpty { "-" },
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }

    private fun copyReport() {
        val manager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        manager.setPrimaryClip(ClipData.newPlainText("crash", report))
        android.widget.Toast.makeText(this, "日志已复制", android.widget.Toast.LENGTH_SHORT).show()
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
