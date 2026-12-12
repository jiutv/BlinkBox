package com.github.tvbox.osc.ui.dialog

import android.content.Context
import android.content.DialogInterface
import android.view.View
import com.chad.library.adapter.base.BaseQuickAdapter
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.adapter.QuickSearchAdapter
import com.github.tvbox.osc.ui.adapter.SearchWordAdapter
import com.owen.tvrecyclerview.widget.TvRecyclerView
import com.owen.tvrecyclerview.widget.V7LinearLayoutManager
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

class QuickSearchDialog(context: Context) : BaseDialog(context, R.style.CustomDialogStyleDim) {

    private lateinit var searchWordAdapter: SearchWordAdapter
    private lateinit var searchAdapter: QuickSearchAdapter
    private lateinit var mGridView: TvRecyclerView
    private lateinit var mGridViewWord: TvRecyclerView

    init {
        setCanceledOnTouchOutside(false)
        setCancelable(true)
        setContentView(R.layout.dialog_quick_search)
        init(context)
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    fun refresh(event: RefreshEvent) {
        if (event.type == RefreshEvent.TYPE_QUICK_SEARCH) {
            if (event.obj != null) {
                @Suppress("UNCHECKED_CAST")
                val data = event.obj as List<Movie.Video>
                searchAdapter.addData(data)
            }
        } else if (event.type == RefreshEvent.TYPE_QUICK_SEARCH_WORD) {
            if (event.obj != null) {
                @Suppress("UNCHECKED_CAST")
                val data = event.obj as List<String>
                searchWordAdapter.setNewData(data)
            }
        }
    }

    private fun init(context: Context) {
        EventBus.getDefault().register(this)
        setOnDismissListener(object : DialogInterface.OnDismissListener {
            override fun onDismiss(dialog: DialogInterface) {
                EventBus.getDefault().unregister(this@QuickSearchDialog)
            }
        })
        mGridView = findViewById(R.id.mGridView)
        searchAdapter = QuickSearchAdapter()
        mGridView.setHasFixedSize(true)
        // lite
        mGridView.layoutManager = V7LinearLayoutManager(getContext(), 1, false)
        // with preview
        // mGridView.setLayoutManager(new V7GridLayoutManager(getContext(), 3));
        mGridView.adapter = searchAdapter
        searchAdapter.setOnItemClickListener(object : BaseQuickAdapter.OnItemClickListener {
            override fun onItemClick(adapter: BaseQuickAdapter<*, *>, view: View, position: Int) {
                val video = searchAdapter.data[position]
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_SELECT, video))
                dismiss()
            }
        })
        searchAdapter.setNewData(ArrayList<Movie.Video>())
        searchWordAdapter = SearchWordAdapter()
        mGridViewWord = findViewById(R.id.mGridViewWord)
        mGridViewWord.adapter = searchWordAdapter
        mGridViewWord.layoutManager = V7LinearLayoutManager(context, 0, false)
        searchWordAdapter.setOnItemClickListener(object : BaseQuickAdapter.OnItemClickListener {
            override fun onItemClick(adapter: BaseQuickAdapter<*, *>, view: View, position: Int) {
                searchAdapter.setNewData(ArrayList<Movie.Video>())
                EventBus.getDefault().post(
                    RefreshEvent(RefreshEvent.TYPE_QUICK_SEARCH_WORD_CHANGE, searchWordAdapter.data[position])
                )
            }
        })
        searchWordAdapter.setNewData(ArrayList<String>())
    }
}
