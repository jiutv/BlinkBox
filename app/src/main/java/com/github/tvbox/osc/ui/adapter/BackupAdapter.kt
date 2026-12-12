package com.github.tvbox.osc.ui.adapter

import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.BaseViewHolder
import com.github.tvbox.osc.R

class BackupAdapter : BaseQuickAdapter<String, BaseViewHolder>(R.layout.item_dialog_backup, ArrayList<String>()) {

    override fun convert(helper: BaseViewHolder, item: String) {
        helper.setText(R.id.tvName, item)
        helper.addOnClickListener(R.id.tvName)
        helper.addOnClickListener(R.id.tvDel)
    }
}
