package com.midegg.app.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.midegg.app.R
import com.midegg.app.model.KeyMapping
import com.midegg.app.model.TriggerType

class MappingAdapter(
    private val onDelete: (KeyMapping) -> Unit
) : RecyclerView.Adapter<MappingAdapter.VH>() {

    private val items = mutableListOf<KeyMapping>()

    fun submit(list: List<KeyMapping>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(v: View, private val onDelete: (KeyMapping) -> Unit) : RecyclerView.ViewHolder(v) {
        private val tv = v.findViewById<TextView>(R.id.tvMapping)
        private val btn = v.findViewById<View>(R.id.btnDelete)
        private var current: KeyMapping? = null

        init {
            btn.setOnClickListener { current?.let(onDelete) }
        }

        fun bind(m: KeyMapping) {
            current = m
            val type = if (m.type == TriggerType.TAP) "单击" else "长按"
            val label = if (m.label.isNotBlank()) "「${m.label}」" else ""
            tv.text = "音符 ${m.note} → (${"%.2f".format(m.x)}, ${"%.2f".format(m.y)}) $type $label"
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_mapping, parent, false)
        return VH(v, onDelete)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])
    override fun getItemCount() = items.size
}
