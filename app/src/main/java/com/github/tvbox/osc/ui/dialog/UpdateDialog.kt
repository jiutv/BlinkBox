package com.github.tvbox.osc.ui.dialog

import android.content.Context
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

    init {
        setContentView(R.layout.dialog_update)
        progressBar = findViewById(R.id.updateProgress)
        tvProgress = findViewById(R.id.tvProgress)
        btnUpdate = findViewById(R.id.btnUpdate)
        findViewById<TextView>(R.id.tvVersion).text =
            "当前 v${AppUpdate.currentVersionName(context)}  →  最新 v${info.version}"
        findViewById<TextView>(R.id.tvNotes).text =
            info.notes.trim().ifEmpty { "暂无更新说明" }
        findViewById<TextView>(R.id.btnLater).setOnClickListener { dismiss() }
        btnUpdate.setOnClickListener { startDownload() }
    }

    private fun startDownload() {
        btnUpdate.isEnabled = false
        progressBar.visibility = View.VISIBLE
        tvProgress.visibility = View.VISIBLE
        AppUpdate.download(context, info, onProgress = { percent ->
            progressBar.progress = percent
            tvProgress.text = "$percent%"
        }, onDone = { file, error ->
            dismiss()
            if (file != null) {
                AppUpdate.install(context, file)
            } else {
                Toast.makeText(context, error ?: "下载失败，请稍后重试", Toast.LENGTH_LONG).show()
            }
        })
    }
}
