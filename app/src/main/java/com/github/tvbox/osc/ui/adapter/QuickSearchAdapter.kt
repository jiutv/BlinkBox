package com.github.tvbox.osc.ui.adapter

import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.BaseViewHolder
import com.github.tvbox.osc.R
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.Movie

/**
 * @author pj567
 * @date :2020/12/23
 */
class QuickSearchAdapter : BaseQuickAdapter<Movie.Video, BaseViewHolder>(R.layout.item_quick_search_lite, ArrayList<Movie.Video>()) {

    override fun convert(helper: BaseViewHolder, item: Movie.Video) {
        helper.setText(
            R.id.tvName,
            String.format(
                "%s  %s %s %s",
                ApiConfig.get().getSource(item.sourceKey)?.name ?: "",
                item.name,
                item.type ?: "",
                item.note ?: ""
            )
        )
    }
}
