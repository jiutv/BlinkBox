package com.github.tvbox.osc.ui.adapter

import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.BaseViewHolder
import com.github.tvbox.osc.R

/**
 * @author pj567
 * @date :2020/12/23
 */
class SearchWordAdapter : BaseQuickAdapter<String, BaseViewHolder>(R.layout.item_search_word_split, ArrayList<String>()) {

    override fun convert(helper: BaseViewHolder, item: String) {
        helper.setText(R.id.tvSearchWord, item)
    }
}
