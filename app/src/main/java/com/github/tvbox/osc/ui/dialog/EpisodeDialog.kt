package com.github.tvbox.osc.ui.dialog

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.chad.library.adapter.base.BaseQuickAdapter
import com.chad.library.adapter.base.BaseViewHolder
import com.github.tvbox.osc.R
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.util.FastClickCheckUtil
import com.owen.tvrecyclerview.widget.TvRecyclerView
import com.owen.tvrecyclerview.widget.V7GridLayoutManager

class EpisodeDialog(
    context: Context,
    title: String,
    episodes: List<VodInfo.VodSeries>?,
    selectedPosition: Int,
    private val listener: EpisodeSelectListener?
) : BaseDialog(context) {

    interface EpisodeSelectListener {
        fun selectEpisode(position: Int)
    }

    private val episodes: List<VodInfo.VodSeries> = episodes?.let { ArrayList(it) } ?: ArrayList()
    private val selectedPosition: Int =
        Math.max(0, Math.min(selectedPosition, Math.max(0, this.episodes.size - 1)))

    init {
        if (context is Activity) setOwnerActivity(context)
        setContentView(R.layout.dialog_episode)
        init(title)
    }

    private fun init(title: String) {
        val episodeTitle = findViewById<TextView>(R.id.episode_title)
        episodeTitle.text = title
        findViewById<View>(R.id.episode_dismiss).setOnClickListener { dismiss() }

        val episodeList = findViewById<TvRecyclerView>(R.id.episode_list)
        val adapter = EpisodeAdapter(selectedPosition)
        episodeList.setHasFixedSize(true)
        val layoutManager = V7GridLayoutManager(getContext(), 1)
        episodeList.layoutManager = layoutManager
        episodeList.adapter = adapter
        adapter.setNewData(episodes)
        val initialGridWidth = getContext().resources.displayMetrics.widthPixels / 2 -
            getContext().resources.getDimensionPixelSize(R.dimen.vs_30) * 2
        if (initialGridWidth > 0) {
            layoutManager.spanCount = getSpanCount(initialGridWidth)
            scrollToSelectedPosition(layoutManager)
            episodeList.setSelectedPosition(selectedPosition)
        }
        adapter.setOnItemClickListener(object : BaseQuickAdapter.OnItemClickListener {
            override fun onItemClick(adapter: BaseQuickAdapter<*, *>, view: View, position: Int) {
                FastClickCheckUtil.check(view)
                dismiss()
                listener?.selectEpisode(position)
            }
        })
        episodeList.post(object : Runnable {
            override fun run() {
                if (episodeList.width <= 0) {
                    episodeList.postDelayed(this, 50)
                    return
                }
                val spanCount = getSpanCount(episodeList.width)
                if (layoutManager.spanCount != spanCount) {
                    layoutManager.spanCount = spanCount
                    scrollToSelectedPosition(layoutManager)
                }
                episodeList.setSelectedPosition(selectedPosition)
                requestSelectedEpisodeFocus(episodeList, layoutManager, 0)
            }
        })
    }

    private fun scrollToSelectedPosition(layoutManager: V7GridLayoutManager) {
        // 当前集上方预留两排，避免贴在顶部时遥控上键找不到可移动的焦点项。
        val rowsBeforeSelected = 2
        val startPosition = Math.max(0, selectedPosition - layoutManager.spanCount * rowsBeforeSelected)
        layoutManager.scrollToPositionWithOffset(startPosition, 0)
    }

    private fun requestSelectedEpisodeFocus(
        episodeList: TvRecyclerView,
        layoutManager: V7GridLayoutManager,
        retryCount: Int
    ) {
        episodeList.postDelayed(object : Runnable {
            override fun run() {
                val selectedView = layoutManager.findViewByPosition(selectedPosition)
                if (selectedView != null) {
                    selectedView.requestFocus()
                } else if (retryCount < 3) {
                    scrollToSelectedPosition(layoutManager)
                    requestSelectedEpisodeFocus(episodeList, layoutManager, retryCount + 1)
                }
            }
        }, 50)
    }

    private fun getSpanCount(gridWidth: Int): Int {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = getContext().resources.getDimension(R.dimen.ts_20)
        val bounds = Rect()
        var maxTextWidth = 1
        for (episode in episodes) {
            val name = episode.name ?: ""
            paint.getTextBounds(name, 0, name.length, bounds)
            maxTextWidth = Math.max(maxTextWidth, bounds.width())
        }
        val itemPadding = getContext().resources.getDimensionPixelSize(R.dimen.vs_10) * 2
        val itemMargin = getContext().resources.getDimensionPixelSize(R.dimen.vs_5) * 2
        val itemWidth = maxTextWidth + itemPadding + itemMargin
        return Math.max(1, Math.min(4, gridWidth / Math.max(1, itemWidth)))
    }

    override fun show() {
        super.show()
        if (!isShowing) return
        window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
    }

    private class EpisodeAdapter(private val selectedPosition: Int) :
        BaseQuickAdapter<VodInfo.VodSeries, BaseViewHolder>(R.layout.item_series, ArrayList<VodInfo.VodSeries>()) {

        override fun convert(helper: BaseViewHolder, item: VodInfo.VodSeries) {
            val series = helper.getView<TextView>(R.id.tvSeries)
            series.text = item?.name ?: ""
            series.setTextColor(
                if (helper.layoutPosition == selectedPosition) {
                    mContext.resources.getColor(R.color.color_02F8E1)
                } else {
                    Color.WHITE
                }
            )
        }
    }
}
