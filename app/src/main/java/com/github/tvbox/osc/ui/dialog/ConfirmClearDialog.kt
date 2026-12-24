package com.github.tvbox.osc.ui.dialog

import android.content.Context
import android.widget.TextView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.util.DramaCollectStore
import com.github.tvbox.osc.util.DramaHistoryStore
import com.github.tvbox.osc.util.WatchLaterStore
import org.greenrobot.eventbus.EventBus

class ConfirmClearDialog(context: Context, type: String) : BaseDialog(context) {

    init {
        setContentView(R.layout.dialog_confirm)
        setCanceledOnTouchOutside(true)
        val tvYes = findViewById<TextView>(R.id.btnConfirm)
        val tvNo = findViewById<TextView>(R.id.btnCancel)

        tvYes.setOnClickListener {
            when (type) {
                "Collect" -> RoomDataManger.deleteVodCollectAll()
                "History" -> RoomDataManger.deleteVodRecordAll()
                "DramaCollect" -> DramaCollectStore.clear()
                "DramaHistory" -> DramaHistoryStore.clear()
                "WatchLater" -> WatchLaterStore.clear()
            }
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
            dismiss()
        }
        tvNo.setOnClickListener { dismiss() }
    }
}
