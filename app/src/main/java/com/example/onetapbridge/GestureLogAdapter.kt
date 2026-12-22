
package com.example.onetapbridge

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Satu entri log gestur. */
data class GestureLogEntry(val time: String, val gesture: String)

/**
 * Adapter daftar log gestur. Menampilkan tiap entri pada barisnya sendiri
 * (item_gesture_log.xml) sehingga tidak ada output yang saling menimpa.
 */
class GestureLogAdapter : RecyclerView.Adapter<GestureLogAdapter.ViewHolder>() {

    private val items = mutableListOf<GestureLogEntry>()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val time: TextView = view.findViewById(R.id.itemTime)
        val gesture: TextView = view.findViewById(R.id.itemGesture)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_gesture_log, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = items[position]
        holder.time.text = entry.time
        holder.gesture.text = entry.gesture
    }

    override fun getItemCount(): Int = items.size

    /** Tambahkan entri terbaru di atas. */
    fun add(entry: GestureLogEntry) {
        items.add(0, entry)
        notifyItemInserted(0)
    }

    fun clear() {
        val size = items.size
        items.clear()
        notifyItemRangeRemoved(0, size)
    }
}
