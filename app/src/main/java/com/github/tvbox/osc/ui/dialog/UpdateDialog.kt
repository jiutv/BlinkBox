package com.github.tvbox.osc.ui.dialog

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import com.github.tvbox.osc.R
import com.github.tvbox.osc.util.AppUpdate

/** 在线更新弹窗：展示版本与更新说明，可直接下载安装 */
class UpdateDialog(context: Context, private val info: AppUpdate.Info) : BaseDialog(context) {

    private lateinit var progressBar: ProgressBar
    private lateinit var tvProgress: TextView
    private lateinit var btnUpdate: TextView
    private lateinit var btnLater: TextView
    private lateinit var btnBrowser: TextView
    private var downloading = false

    init {
        setContentView(R.layout.dialog_update)
        // 点击弹窗外空白区域不关闭，避免误触打断更新
        setCanceledOnTouchOutside(false)
        progressBar = findViewById(R.id.updateProgress)
        tvProgress = findViewById(R.id.tvProgress)
        btnUpdate = findViewById(R.id.btnUpdate)
        btnLater = findViewById(R.id.btnLater)
        btnBrowser = findViewById(R.id.btnBrowser)
        findViewById<TextView>(R.id.tvVersion).text =
            "当前 v${AppUpdate.currentVersionName(context)}  →  最新 v${info.version}"
        findViewById<TextView>(R.id.tvNotes).text =
            info.notes.trim().ifEmpty { "暂无更新说明" }
        btnLater.setOnClickListener {
            if (!downloading) dismiss()
        }
        btnUpdate.setOnClickListener { startDownload() }
        btnBrowser.setOnClickListener { openBrowser() }
    }

    private fun openBrowser() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdate.browserUrl(info)))
            context.startActivity(intent)
        } catch (e: Throwable) {
            Toast.makeText(context, "无法打开浏览器：${e.message ?: "未知错误"}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun cancel() {
        // 下载中禁止返回键/外部点击取消弹窗
        if (!downloading) super.cancel()
    }

    private fun startDownload() {
        if (downloading) return
        downloading = true
        btnUpdate.isEnabled = false
        btnLater.isEnabled = false
        btnLater.alpha = 0.4f
        btnBrowser.visibility = View.GONE
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
        tvProgress.visibility = View.VISIBLE
        AppUpdate.download(context, info, onProgress = { percent ->
            progressBar.progress = percent
        }, onStatus = { status ->
            tvProgress.text = status
        }, onDone = { file, error ->
            if (file != null) {
                downloading = false
                dismiss()
                AppUpdate.install(context, file)
            } else {
                // 失败时保留弹窗并允许重新下载，不用重新打开更新检查
                downloading = false
                btnUpdate.isEnabled = true
                btnLater.isEnabled = true
                btnLater.alpha = 1f
                btnBrowser.visibility = View.VISIBLE
                progressBar.progress = 0
                tvProgress.text = error ?: "下载失败，请稍后重试"
                Toast.makeText(context, error ?: "下载失败，请稍后重试", Toast.LENGTH_LONG).show()
            }
        })
    }
}
