package com.github.tvbox.osc.ui.dialog

import android.content.Context
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import com.github.tvbox.osc.R
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter
import com.owen.tvrecyclerview.widget.TvRecyclerView
import com.owen.tvrecyclerview.widget.V7GridLayoutManager

class SelectDialog<T> : BaseDialog {

    constructor(context: Context) : super(context) {
        setContentView(R.layout.dialog_select)
    }

    constructor(context: Context, resId: Int) : super(context) {
        setContentView(resId)
    }

    fun setTip(tip: String) {
        findViewById<TextView>(R.id.title).text = tip
    }

    /** 列表改为多列网格（默认单列） */
    fun setColumns(columns: Int) {
        if (columns <= 1) return
        val tvRecyclerView = findViewById<TvRecyclerView>(R.id.list)
        tvRecyclerView.layoutManager = V7GridLayoutManager(context, columns)
    }

    fun setAdapter(
        dialogInterface: SelectDialogAdapter.SelectDialogInterface<T>,
        diffCallback: DiffUtil.ItemCallback<T>,
        data: List<T>,
        select: Int
    ) {
        val selectIdx = select
        val adapter = SelectDialogAdapter(dialogInterface, diffCallback)
        adapter.setData(data, select)
        val tvRecyclerView = findViewById<TvRecyclerView>(R.id.list)
        tvRecyclerView.adapter = adapter
        tvRecyclerView.setSelectedPosition(select)
        if (select < 10) {
            tvRecyclerView.setSelection(select)
        }
        tvRecyclerView.post {
            if (selectIdx >= 10) {
                tvRecyclerView.smoothScrollToPosition(selectIdx)
                tvRecyclerView.setSelectionWithSmooth(selectIdx)
            }
        }
    }
}
