package com.github.tvbox.osc.ui.dialog

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.ui.adapter.CheckboxSearchAdapter
import com.github.tvbox.osc.util.FastClickCheckUtil
import com.owen.tvrecyclerview.widget.TvRecyclerView
import com.owen.tvrecyclerview.widget.V7GridLayoutManager
import me.jessyan.autosize.utils.AutoSizeUtils
import kotlin.math.floor

class SearchCheckboxDialog(
    context: Context,
    sourceList: List<SourceBean>,
    checkedSources: HashMap<String, String>?
) : BaseDialog(context) {

    private lateinit var mGridView: TvRecyclerView
    private lateinit var checkboxSearchAdapter: CheckboxSearchAdapter
    var mSourceList: List<SourceBean> = sourceList
    private lateinit var checkAll: TextView
    private lateinit var clearAll: TextView

    var mCheckSourcees: HashMap<String, String> = checkedSources ?: HashMap()

    init {
        if (context is Activity) {
            setOwnerActivity(context)
        }
        setCanceledOnTouchOutside(false)
        setCancelable(true)
        mSourceList = sourceList
        setContentView(R.layout.dialog_checkbox_search)
        initView(context)
    }

    override fun dismiss() {
        checkboxSearchAdapter.setMCheckedSources()
        super.dismiss()
    }

    private fun initView(context: Context) {
        mGridView = findViewById(R.id.mGridView)
        checkAll = findViewById(R.id.checkAll)
        clearAll = findViewById(R.id.clearAll)
        checkboxSearchAdapter = CheckboxSearchAdapter(object : DiffUtil.ItemCallback<SourceBean>() {
            override fun areItemsTheSame(oldItem: SourceBean, newItem: SourceBean): Boolean {
                return oldItem.key == newItem.key
            }

            override fun areContentsTheSame(oldItem: SourceBean, newItem: SourceBean): Boolean {
                return oldItem.name == newItem.name
            }
        })
        mGridView.setHasFixedSize(true)

        val size = mSourceList.size
        var spanCount = floor(size / 10.0).toInt()
        if (spanCount <= 0) spanCount = 1
        if (spanCount > 3) spanCount = 3
        mGridView.layoutManager = V7GridLayoutManager(getContext(), spanCount)
        val root = findViewById<View>(R.id.root)
        val clp: ViewGroup.LayoutParams = root.layoutParams
        clp.width = AutoSizeUtils.mm2px(getContext(), (400 + 260 * (spanCount - 1)).toFloat())

        mGridView.adapter = checkboxSearchAdapter
        checkboxSearchAdapter.setData(mSourceList, mCheckSourcees)

        checkAll.setOnClickListener { view ->
            FastClickCheckUtil.check(view)
            mCheckSourcees = HashMap()
            for (sourceBean in mSourceList) {
                mCheckSourcees[sourceBean.key] = "1"
            }
            checkboxSearchAdapter.setData(mSourceList, mCheckSourcees)
        }
        clearAll.setOnClickListener { view ->
            FastClickCheckUtil.check(view)
            mCheckSourcees = HashMap()
            checkboxSearchAdapter.setData(mSourceList, mCheckSourcees)
        }
    }

    fun updateSourceList(sourceBeanList: List<SourceBean>) {
        mSourceList = sourceBeanList
        checkboxSearchAdapter.setData(mSourceList, mCheckSourcees)
    }
}
