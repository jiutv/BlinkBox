package com.github.tvbox.osc.ui.activity

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.ui.component.BlinkBackButton
import java.io.File
import java.text.DecimalFormat

/**
 * 本地文件选择（Compose）
 */
class LocalFileActivity : ComposeActivity() {

    companion object {
        const val EXTRA_LIVE = "live"
        private val SIZE_FORMAT = DecimalFormat("0.#")
    }

    private var pageTitle by mutableStateOf("")
    private var currentPath by mutableStateOf("")
    private var files by mutableStateOf<List<File>>(emptyList())
    private var currentDir: File? = null
    private var rootDir: File? = null

    override fun init() {
        super.init()
        initRoot()
        val live = intent?.getBooleanExtra(EXTRA_LIVE, false) ?: false
        pageTitle = if (live) "选择直播配置文件" else "选择点播配置文件"
        loadDir(rootDir)
    }

    private fun initRoot() {
        val storage = Environment.getExternalStorageDirectory()
        val tvBox = File(storage, "TVBox")
        if (!tvBox.exists()) tvBox.mkdirs()
        rootDir = if (tvBox.exists() && tvBox.isDirectory) tvBox else storage
    }

    private fun loadDir(dir: File?) {
        if (dir == null || !dir.exists() || !dir.isDirectory) {
            Toast.makeText(this, "无法打开目录", Toast.LENGTH_SHORT).show()
            return
        }
        currentDir = dir
        currentPath = dir.absolutePath
        val parent = if (isStorageRoot(dir)) null else dir.parentFile
        val list = mutableListOf<File>()
        if (parent != null) list.add(parent)
        dir.listFiles()?.let { list.addAll(it) }
        list.sortWith(Comparator { left, right ->
            when {
                parent != null && left == parent -> -1
                parent != null && right == parent -> 1
                left.isDirectory != right.isDirectory -> if (left.isDirectory) -1 else 1
                else -> left.name.compareTo(right.name, ignoreCase = true)
            }
        })
        files = list
    }

    private fun open(item: File) {
        if (item.isDirectory) {
            loadDir(item)
            return
        }
        val data = Intent().apply { setData(Uri.fromFile(item)) }
        setResult(Activity.RESULT_OK, data)
        finish()
    }

    override fun onBackPressed() {
        val dir = currentDir
        if (dir != null && !isStorageRoot(dir) && dir.parentFile != null) {
            loadDir(dir.parentFile)
            return
        }
        super.onBackPressed()
    }

    private fun isStorageRoot(dir: File): Boolean {
        return try {
            Environment.getExternalStorageDirectory().canonicalPath == dir.canonicalPath
        } catch (ignored: Throwable) {
            Environment.getExternalStorageDirectory().absolutePath == dir.absolutePath
        }
    }

    @Composable
    override fun Content() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlinkBackButton(onClick = { onBackPressed() })
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = pageTitle,
                    color = BlinkColors.TextPrimary,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = currentPath,
                color = BlinkColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp)
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items = files, key = { it.absolutePath }) { item ->
                    FileRow(
                        item = item,
                        isParent = currentDir?.parentFile != null && item == currentDir?.parentFile,
                        onClick = { open(item) }
                    )
                }
            }
            if (files.isEmpty()) {
                Text(
                    text = "当前目录为空",
                    color = BlinkColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                )
            }
        }
    }

    @Composable
    private fun FileRow(item: File, isParent: Boolean, onClick: () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (item.isDirectory) "目录" else "文件",
                color = BlinkColors.TextPrimary,
                fontSize = 13.sp,
                maxLines = 1,
                modifier = Modifier.width(40.dp)
            )
            Text(
                text = if (isParent) ".." else item.name,
                color = BlinkColors.TextPrimary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            Text(
                text = if (item.isDirectory) "进入" else formatSize(item.length()),
                color = BlinkColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(90.dp)
            )
        }
    }

    private fun formatSize(size: Long): String {
        if (size < 1024) return "$size B"
        val kb = size / 1024.0
        if (kb < 1024) return SIZE_FORMAT.format(kb) + " KB"
        val mb = kb / 1024.0
        if (mb < 1024) return SIZE_FORMAT.format(mb) + " MB"
        return SIZE_FORMAT.format(mb / 1024.0) + " GB"
    }
}
