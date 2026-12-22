package com.github.tvbox.osc.ui.activity

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.server.RemoteServer
import com.github.tvbox.osc.ui.component.BlinkBackButton
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.tv.QRCodeGen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 局域网传文件（Compose）：二维码 + 上传进度 + 已上传文件列表
 */
class TransferActivity : ComposeActivity() {

    private var address: String = ""
    private var qrCode: Bitmap? by mutableStateOf(null)
    private var addressTip by mutableStateOf("")
    private var files by mutableStateOf<List<File>>(emptyList())
    private var transferProgress by mutableStateOf(0)
    private var statusText by mutableStateOf("等待网页上传")
    private var progressName: String = ""
    private var fileSignature: String? = null
    private var pollJob: Job? = null

    override fun init() {
        super.init()
        address = ControlManager.get().getAddress(false)
        val page = address + "transfer.html"
        addressTip = "手机或电脑扫描二维码，或访问：\n$page"
        qrCode = QRCodeGen.generateBitmap(page, 420, 420)
        loadFiles()
    }

    override fun onResume() {
        super.onResume()
        pollJob?.cancel()
        pollJob = lifecycleScope.launch {
            var tick = 0
            while (isActive) {
                // 文件列表 2 秒刷新一次，上传进度 800ms 刷新一次
                if (tick % 3 == 0) loadFiles()
                pollProgress()
                tick++
                delay(800)
            }
        }
    }

    override fun onPause() {
        pollJob?.cancel()
        pollJob = null
        super.onPause()
    }

    private suspend fun pollProgress() {
        val value = withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(address + "transfer/progress").openConnection() as HttpURLConnection
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readLine() }
            } catch (ignored: Throwable) {
                null
            } finally {
                connection?.disconnect()
            }
        } ?: return
        try {
            val json = JSONObject(value)
            val percent = json.optInt("progress", 0)
            val name = json.optString("name", "")
            progressName = name
            val fileReady = percent >= 100 && hasTransferFile(name)
            val displayPercent = if (percent >= 100 && !fileReady) 99 else percent
            transferProgress = displayPercent
            statusText = when {
                displayPercent in 1..99 && name.isNotEmpty() -> "正在上传 $name（$displayPercent%）"
                fileReady -> "最近一次上传完成"
                percent >= 100 -> "正在确认 " + name.ifEmpty { "文件" }
                else -> "等待网页上传"
            }
        } catch (ignored: Throwable) {
            // 网页上传进度接口偶发异常，忽略
        }
    }

    private fun hasTransferFile(name: String): Boolean {
        if (name.isEmpty()) return false
        val fs = RemoteServer.getTransferDirectory().listFiles() ?: return false
        return fs.any { it.isFile && name == it.name }
    }

    private fun loadFiles() {
        val dir = RemoteServer.getTransferDirectory()
        val fs = dir.listFiles()
        if (transferProgress > 0 && progressName.isNotEmpty() && fs != null) {
            if (fs.any { it.isFile && progressName == it.name }) {
                progressName = ""
                transferProgress = 0
                statusText = "等待网页上传"
            }
        }
        val signature = buildString {
            fs?.forEach { if (it.isFile) append(it.name).append(':').append(it.length()).append(';') }
        }
        if (fileSignature == signature) return
        fileSignature = signature
        files = fs?.filter { it.isFile } ?: emptyList()
    }

    private fun openFile(file: File) {
        val intent = Intent(Intent.ACTION_VIEW)
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            FileProvider.getUriForFile(this, packageName + ".fileprovider", file)
        } else {
            Uri.fromFile(file)
        }
        intent.setDataAndType(uri, mimeType(file.name))
        try {
            startActivity(intent)
        } catch (ignored: ActivityNotFoundException) {
            Toast.makeText(this, "没有找到可以打开此文件的应用", Toast.LENGTH_SHORT).show()
        }
    }

    private fun mimeType(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".apk") -> "application/vnd.android.package-archive"
            lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".avi") -> "video/*"
            lower.endsWith(".mp3") || lower.endsWith(".flac") -> "audio/*"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") -> "image/*"
            else -> "*/*"
        }
    }

    private fun readable(size: Long): String = when {
        size < 1024 -> "$size B"
        size < 1048576 -> "${size / 1024} KB"
        else -> "${size / 1048576} MB"
    }

    @Composable
    override fun Content() {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlinkBackButton(onClick = { finish() })
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "文件传输",
                    color = BlinkColors.TextPrimary,
                    fontSize = 18.sp
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
            Column(
                modifier = Modifier
                    .weight(2f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                qrCode?.let { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "传文件二维码",
                        modifier = Modifier
                            .size(150.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(8.dp)
                    )
                }
                Text(
                    text = addressTip,
                    color = BlinkColors.TextPrimary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 26.sp,
                    modifier = Modifier.padding(top = 14.dp)
                )
                LinearProgressIndicator(
                    progress = transferProgress / 100f,
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .width(220.dp)
                        .height(8.dp)
                )
                Text(
                    text = statusText,
                    color = BlinkColors.TextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(BlinkColors.Divider)
            )
            Column(
                modifier = Modifier
                    .weight(3f)
                    .fillMaxHeight()
                    .padding(start = 16.dp, top = 6.dp, bottom = 8.dp)
            ) {
                Text(
                    text = "已上传文件",
                    color = BlinkColors.TextPrimary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                if (files.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "暂无文件", color = BlinkColors.TextTertiary, fontSize = 20.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(items = files, key = { it.absolutePath }) { file ->
                            TransferFileRow(
                                file = file,
                                sizeLabel = readable(file.length()),
                                onClick = { openFile(file) },
                                onDelete = {
                                    if (file.delete()) loadFiles()
                                }
                            )
                        }
                    }
                }
            }
            }
        }
    }

    @Composable
    private fun TransferFileRow(
        file: File,
        sizeLabel: String,
        onClick: () -> Unit,
        onDelete: () -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "${file.name}  $sizeLabel",
                    color = BlinkColors.TextPrimary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .width(70.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(BlinkColors.Error.copy(alpha = 0.14f))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "删除", color = BlinkColors.Error, fontSize = 18.sp)
            }
        }
    }
}
