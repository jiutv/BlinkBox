package com.github.tvbox.osc.ui.dialog

import android.content.Context
import android.widget.TextView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.event.RefreshEvent
import org.greenrobot.eventbus.EventBus

class ConfirmClearDialog(context: Context, type: String) : BaseDialog(context) {

    init {
        setContentView(R.layout.dialog_confirm)
        setCanceledOnTouchOutside(true)
        val tvYes = findViewById<TextView>(R.id.btnConfirm)
        val tvNo = findViewById<TextView>(R.id.btnCancel)

        tvYes.setOnClickListener {
            if ("Collect" == type) {
                RoomDataManger.deleteVodCollectAll()
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
            } else if ("History" == type) {
                RoomDataManger.deleteVodRecordAll()
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
            }
            dismiss()
        }
        tvNo.setOnClickListener { dismiss() }
    }
}
