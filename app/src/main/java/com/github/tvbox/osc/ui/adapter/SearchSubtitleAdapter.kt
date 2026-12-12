package com.github.tvbox.osc.ui.adapter

import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.BaseViewHolder
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.Subtitle

class SearchSubtitleAdapter : BaseQuickAdapter<Subtitle, BaseViewHolder>(R.layout.item_search_subtitle_result, ArrayList<Subtitle>()) {

    override fun convert(helper: BaseViewHolder, item: Subtitle) {
        helper.setText(R.id.subtitleName, item.name)
        helper.setText(R.id.subtitleNameInfo, if (item.isZip) "压缩包" else "文件")
    }
}
