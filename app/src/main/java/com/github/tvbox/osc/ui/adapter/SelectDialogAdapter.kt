package com.github.tvbox.osc.ui.adapter

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.tvbox.osc.R

class SelectDialogAdapter<T>(
    private val dialogInterface: SelectDialogInterface<T>,
    diffCallback: DiffUtil.ItemCallback<T>
) : ListAdapter<T, SelectDialogAdapter.SelectViewHolder>(diffCallback) {

    class SelectViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

    interface SelectDialogInterface<T> {
        fun click(value: T, pos: Int)

        fun getDisplay(value: T): String
    }

    companion object {
        @JvmField
        val stringDiff = object : DiffUtil.ItemCallback<String>() {
            override fun areItemsTheSame(oldItem: String, newItem: String): Boolean = oldItem == newItem

            override fun areContentsTheSame(oldItem: String, newItem: String): Boolean = oldItem == newItem
        }
    }

    private val data = ArrayList<T>()
    private var select = 0

    fun setData(newData: List<T>, defaultSelect: Int) {
        data.clear()
        data.addAll(newData)
        select = defaultSelect
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = data.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SelectViewHolder {
        return SelectViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_dialog_select, parent, false)
        )
    }

    @SuppressLint("RecyclerView")
    override fun onBindViewHolder(holder: SelectViewHolder, position: Int) {
        val value = data[position]
        val name = dialogInterface.getDisplay(value)
        val view = holder.itemView.findViewById<TextView>(R.id.tvName)
        if (position == select) {
            view.setTextColor(0xff8B5CF6.toInt())
            view.typeface = Typeface.defaultFromStyle(Typeface.BOLD)
        } else {
            view.setTextColor(0xFF2A1E26.toInt())
            view.typeface = Typeface.defaultFromStyle(Typeface.NORMAL)
        }
        view.text = name
        holder.itemView.setOnClickListener {
            if (position == select) return@setOnClickListener
            notifyItemChanged(select)
            select = position
            notifyItemChanged(select)
            dialogInterface.click(value, position)
        }
    }
}
