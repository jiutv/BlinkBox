package com.github.tvbox.osc.ui.dialog

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.base.BaseActivity
import com.github.tvbox.osc.dlna.CastDevice
import com.github.tvbox.osc.dlna.CastVideo
import com.github.tvbox.osc.dlna.DLNACastManager
import com.github.tvbox.osc.player.thirdparty.RemoteTVBox
import com.owen.tvrecyclerview.widget.TvRecyclerView
import okhttp3.Call
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.LinkedHashMap

class CastDeviceDialog(context: Context, private val video: CastVideo) : BaseDialog(context) {

    private val handler = Handler(Looper.getMainLooper())
    private val devices = LinkedHashMap<String, CastDevice>()
    private val adapter = DeviceAdapter()
    private var onCastListener: OnCastListener? = null
    private lateinit var title: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var tvScanning: TextView
    private lateinit var tvEmpty: TextView
    private var searchFinished = false

    init {
        setContentView(R.layout.dialog_cast)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = findViewById(R.id.title)
        progressBar = findViewById(R.id.progressBar)
        tvScanning = findViewById(R.id.tvScanning)
        tvEmpty = findViewById(R.id.tvEmpty)
        val btnRefresh = findViewById<TextView>(R.id.btnRefresh)
        val btnCancel = findViewById<TextView>(R.id.btnCancel)
        val list = findViewById<TvRecyclerView>(R.id.list)
        list.adapter = adapter
        title.text = "投屏到设备"
        btnRefresh.setOnClickListener { refreshDevices() }
        btnCancel.setOnClickListener { dismiss() }
        if (isImmersiveLandscape()) {
            applySideDrawerLayout()
        } else {
            applyCompactLayoutIfNeeded()
        }
        searchDevices()
    }

    /** 横屏全屏播放时，投屏改为从右侧滑入的侧边抽屉，与播放器分栏显示 */
    private fun isImmersiveLandscape(): Boolean {
        if (context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) {
            return false
        }
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is BaseActivity) return ctx.isImmersiveMode()
            ctx = ctx.baseContext
        }
        return false
    }

    private fun applySideDrawerLayout() {
        val dm = context.resources.displayMetrics
        val density = dm.density
        fun dp(value: Float): Int = (value * density).toInt()
        val drawerWidth = (dm.widthPixels * 0.40f).toInt()
            .coerceAtLeast(dp(280f))
            .coerceAtMost((dm.widthPixels * 0.50f).toInt())
        window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            setWindowAnimations(R.style.SideDrawerDialogAnim)
        }
        setCanceledOnTouchOutside(true)

        val wrapper = findViewById<View>(R.id.cast_dialog_wrapper)
        wrapper.layoutParams = (wrapper.layoutParams ?: ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )).apply {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = ViewGroup.LayoutParams.MATCH_PARENT
        }
        val scrim = findViewById<View>(R.id.cast_drawer_scrim)
        scrim.visibility = View.VISIBLE
        scrim.setOnClickListener { dismiss() }

        val root = findViewById<View>(R.id.cast_root)
        root.setBackgroundResource(R.drawable.bg_side_drawer_panel)
        root.isClickable = true
        root.layoutParams = android.widget.FrameLayout.LayoutParams(
            drawerWidth,
            ViewGroup.LayoutParams.MATCH_PARENT,
            Gravity.END or Gravity.TOP
        )
        root.setPadding(dp(18f), dp(18f), dp(18f), dp(14f))

        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)

        val tip = findViewById<TextView>(R.id.tvCastTip)
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        tip.setLineSpacing(dp(2f).toFloat(), 1f)
        (tip.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.topMargin = dp(6f)
            tip.layoutParams = it
        }

        val listBox = findViewById<View>(R.id.cast_list_container)
        listBox.layoutParams = (listBox.layoutParams as? LinearLayout.LayoutParams
            ?: LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0
            )).apply {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = 0
            weight = 1f
            topMargin = dp(10f)
        }
        val scanning = findViewById<TextView>(R.id.tvScanning)
        scanning.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        (scanning.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.topMargin = dp(30f)
            scanning.layoutParams = it
        }
        val empty = findViewById<TextView>(R.id.tvEmpty)
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        val progress = findViewById<View>(R.id.progressBar)
        progress.layoutParams = (progress.layoutParams ?: ViewGroup.LayoutParams(
            dp(34f), dp(34f)
        )).apply {
            width = dp(34f)
            height = dp(34f)
        }

        val buttons = findViewById<View>(R.id.cast_buttons)
        (buttons.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.topMargin = dp(12f)
            buttons.layoutParams = it
        }
        for (id in intArrayOf(R.id.btnRefresh, R.id.btnCancel)) {
            val button = findViewById<TextView>(id)
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            val lp = button.layoutParams as? LinearLayout.LayoutParams ?: continue
            lp.height = dp(38f)
            lp.leftMargin = dp(5f)
            lp.rightMargin = dp(5f)
            button.layoutParams = lp
        }
    }

    /**
     * 横屏全屏（或矮屏）可用高度较小，原布局按宽度缩放后会超出屏幕导致底部按钮被裁剪；
     * 这里按当前屏幕高度压缩边距、列表高度和按钮尺寸，保证弹窗完整显示。
     */
    private fun applyCompactLayoutIfNeeded() {
        val dm = context.resources.displayMetrics
        val density = dm.density
        val heightDp = dm.heightPixels / density
        if (heightDp >= 380f) return
        fun dp(value: Float): Int = (value * density).toInt()

        val root = findViewById<View>(R.id.cast_root)
        root.layoutParams = (root.layoutParams ?: ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )).apply {
            width = (dm.widthPixels * 0.72f).toInt()
            height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        root.setPadding(dp(18f), dp(10f), dp(18f), dp(10f))

        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)

        val tip = findViewById<TextView>(R.id.tvCastTip)
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        tip.setLineSpacing(dp(2f).toFloat(), 1f)
        (tip.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.topMargin = dp(4f)
            tip.layoutParams = it
        }

        val listBox = findViewById<View>(R.id.cast_list_container)
        (listBox.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.height = dp((heightDp * 0.34f).coerceIn(64f, 120f))
            it.topMargin = dp(6f)
            listBox.layoutParams = it
        }
        val scanning = findViewById<TextView>(R.id.tvScanning)
        scanning.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        (scanning.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.topMargin = dp(28f)
            scanning.layoutParams = it
        }
        val empty = findViewById<TextView>(R.id.tvEmpty)
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        val progress = findViewById<View>(R.id.progressBar)
        progress.layoutParams = (progress.layoutParams ?: ViewGroup.LayoutParams(
            dp(32f), dp(32f)
        )).apply {
            width = dp(32f)
            height = dp(32f)
        }

        val buttons = findViewById<View>(R.id.cast_buttons)
        (buttons.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
            it.topMargin = dp(6f)
            buttons.layoutParams = it
        }
        for (id in intArrayOf(R.id.btnRefresh, R.id.btnCancel)) {
            val button = findViewById<TextView>(id)
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            val lp = button.layoutParams as? LinearLayout.LayoutParams ?: continue
            lp.height = dp(34f)
            lp.leftMargin = dp(5f)
            lp.rightMargin = dp(5f)
            button.layoutParams = lp
        }
    }

    override fun dismiss() {
        DLNACastManager.get().setDeviceListener(null)
        DLNACastManager.get().release(getContext())
        super.dismiss()
    }

    fun setOnCastListener(listener: OnCastListener?) {
        this.onCastListener = listener
    }

    private fun searchDevices() {
        searchFinished = false
        updateState()
        searchTvBoxDevices()
        searchDlnaDevices()
        handler.postDelayed({
            searchFinished = true
            updateState()
        }, 15000)
    }

    private fun refreshDevices() {
        handler.removeCallbacksAndMessages(null)
        DLNACastManager.get().setDeviceListener(null)
        DLNACastManager.get().release(getContext())
        devices.clear()
        adapter.setData(ArrayList())
        searchDevices()
    }

    private fun searchTvBoxDevices() {
        Thread {
            RemoteTVBox.searchAvalible(object : RemoteTVBox.Callback() {
                override fun found(viewHost: String, end: Boolean) {
                    handler.post { addDevice(CastDevice.tvbox(viewHost)) }
                }

                override fun fail(all: Boolean, end: Boolean) {
                    if (end) {
                        handler.post { updateTitle() }
                    }
                }
            })
        }.start()
    }

    private fun searchDlnaDevices() {
        DLNACastManager.get().setDeviceListener(object : DLNACastManager.DeviceListener {
            override fun onDeviceChanged() {
                for (device in DLNACastManager.get().getDevices()) {
                    addDevice(device)
                }
            }
        })
        DLNACastManager.get().init(getContext())
        handler.postDelayed({
            DLNACastManager.get().search()
        }, 1000)
    }

    private fun addDevice(device: CastDevice) {
        devices[device.type.toString() + ":" + device.id] = device
        adapter.setData(ArrayList(devices.values))
        updateState()
    }

    private fun updateTitle() {
        updateState()
    }

    private fun updateState() {
        if (!::title.isInitialized) return
        title.text = "投屏到设备"
        val hasDevice = devices.isNotEmpty()
        if (::progressBar.isInitialized) {
            progressBar.visibility = if (!hasDevice && !searchFinished) View.VISIBLE else View.GONE
        }
        if (::tvScanning.isInitialized) {
            tvScanning.visibility = if (!hasDevice && !searchFinished) View.VISIBLE else View.GONE
        }
        if (::tvEmpty.isInitialized) {
            tvEmpty.visibility = if (!hasDevice && searchFinished) View.VISIBLE else View.GONE
        }
    }

    private fun castToDevice(device: CastDevice) {
        if (device.type == CastDevice.TYPE_TVBOX) {
            castToTvBox(device)
            return
        }
        DLNACastManager.get().cast(device, video, object : DLNACastManager.CastCallback {
            override fun onResult(success: Boolean, msg: String?) {
                handleCastResult(success, msg)
            }
        })
    }

    private fun castToTvBox(device: CastDevice) {
        try {
            val url = buildTvBoxUrl(video.url, video.headers)
            val params = HashMap<String, String>()
            params["do"] = "push"
            params["url"] = url
            RemoteTVBox.post("http://" + device.id + "/action", params, object : okhttp3.Callback {
                override fun onFailure(call: Call, e: IOException) {
                    handler.post { handleCastResult(false, "BlinkBox投屏失败") }
                }

                override fun onResponse(call: Call, response: Response) {
                    val ok = try {
                        val body = response.body()
                        body != null && "ok" == body.string()
                    } finally {
                        response.close()
                    }
                    handler.post { handleCastResult(ok, if (ok) "" else "BlinkBox投屏失败") }
                }
            })
        } catch (e: Exception) {
            handleCastResult(false, "BlinkBox投屏失败")
        }
    }

    private fun buildTvBoxUrl(url: String, headers: HashMap<String, String>?): String {
        if (headers == null || headers.isEmpty()) return url
        val jsonObject = JSONObject()
        for ((key, value) in headers) {
            jsonObject.put(key, value)
        }
        val json = jsonObject.toString()
        return url + "@Headers=" + URLEncoder.encode(json, "UTF-8") + "@"
    }

    private fun handleCastResult(success: Boolean, msg: String?) {
        if (success) {
            Toast.makeText(getContext(), "投屏成功", Toast.LENGTH_SHORT).show()
            onCastListener?.onCastSuccess()
            dismiss()
        } else {
            Toast.makeText(
                getContext(),
                if (msg == null || msg.isEmpty()) "投屏失败" else msg,
                Toast.LENGTH_SHORT
            ).show()
            onCastListener?.onCastFailed()
        }
    }

    interface OnCastListener {
        fun onCastSuccess()

        fun onCastFailed()
    }

    private inner class DeviceAdapter : RecyclerView.Adapter<DeviceHolder>() {
        private val data = ArrayList<CastDevice>()

        fun setData(devices: List<CastDevice>) {
            data.clear()
            data.addAll(devices)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceHolder {
            return DeviceHolder(
                LayoutInflater.from(parent.context).inflate(R.layout.item_cast_device, parent, false)
            )
        }

        override fun onBindViewHolder(holder: DeviceHolder, position: Int) {
            val device = data[position]
            val name = holder.itemView.findViewById<TextView>(R.id.tvDeviceName)
            val ip = holder.itemView.findViewById<TextView>(R.id.tvDeviceIp)
            name.text = device.name
            ip.text = (if (device.type == CastDevice.TYPE_DLNA) "DLNA  " else "BlinkBox  ") + device.id
            holder.itemView.setOnClickListener { castToDevice(device) }
        }

        override fun getItemCount(): Int = data.size
    }

    class DeviceHolder(itemView: View) : RecyclerView.ViewHolder(itemView)
}
