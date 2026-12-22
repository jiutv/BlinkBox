package com.github.tvbox.osc.ui.activity

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.base.ComposeActivity
import com.github.tvbox.osc.ui.theme.BlinkColors
import com.github.tvbox.osc.receiver.PushReceiver
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.ui.component.BlinkBackButton
import com.github.tvbox.osc.ui.tv.QRCodeGen
import me.jessyan.autosize.utils.AutoSizeUtils

/**
 * 推送页面（Compose）：二维码 + 剪贴板推送
 */
class PushActivity : ComposeActivity() {

    private var qrCode: Bitmap? by mutableStateOf(null)
    private var addressTip by mutableStateOf("")

    override fun init() {
        super.init()
        refreshQRCode()
    }

    private fun refreshQRCode() {
        val address = ControlManager.get().getAddress(false)
        addressTip = "手机/电脑扫描上方二维码或者直接浏览器访问地址\n$address"
        val size = AutoSizeUtils.mm2px(this, 300f)
        qrCode = QRCodeGen.generateBitmap(address + "push.html", size, size, 4)
    }

    private fun pushClipboard() {
        try {
            val manager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            if (!manager.hasPrimaryClip()) return
            val clip = manager.primaryClip ?: return
            if (clip.itemCount <= 0) return
            val text = clip.getItemAt(0).coerceToText(this)
            if (text != null) {
                PushReceiver.send(this, text.toString().trim())
            }
        } catch (ignored: Throwable) {
            // 剪贴板内容异常时不做处理，保持与原逻辑一致
        }
    }

    @Composable
    override fun Content() {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                qrCode?.let { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "推送二维码",
                        modifier = Modifier.size(200.dp)
                    )
                }
                Text(
                    text = addressTip,
                    color = BlinkColors.TextPrimary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )
                Text(
                    text = "推送剪贴板内容",
                    color = BlinkColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { pushClipboard() }
                        .padding(10.dp)
                )
            }
            BlinkBackButton(
                onClick = { finish() },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            )
        }
    }
}
