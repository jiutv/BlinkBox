package com.github.tvbox.osc.ui.adapter

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.util.SearchHelper

class CheckboxSearchAdapter(diffCallback: DiffUtil.ItemCallback<SourceBean>) :
    ListAdapter<SourceBean, CheckboxSearchAdapter.ViewHolder>(diffCallback) {

    private val data = ArrayList<SourceBean>()
    var mCheckedSources = HashMap<String, String>()

    @SuppressLint("NotifyDataSetChanged")
    fun setData(newData: List<SourceBean>, checkedSources: HashMap<String, String>) {
        data.clear()
        data.addAll(newData)
        mCheckedSources = checkedSources
        notifyDataSetChanged()
    }

    fun setMCheckedSources() {
        SearchHelper.putCheckedSources(mCheckedSources, data.size == mCheckedSources.size)
    }

    override fun getItemCount(): Int = data.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_dialog_checkbox_search, parent, false)
        )
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val pos = holder.adapterPosition
        if (pos == RecyclerView.NO_POSITION) return
        val sourceBean = data[pos]
        val checkBox = holder.oneSearchSource
        checkBox.text = sourceBean.name
        checkBox.setOnCheckedChangeListener(null)
        checkBox.isChecked = mCheckedSources.containsKey(sourceBean.key)
        checkBox.tag = sourceBean
        checkBox.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                mCheckedSources[sourceBean.key] = "1"
            } else {
                mCheckedSources.remove(sourceBean.key)
            }
            notifyItemChanged(pos)
        }
    }

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val oneSearchSource: CheckBox = view.findViewById(R.id.oneSearchSource)
    }
}
