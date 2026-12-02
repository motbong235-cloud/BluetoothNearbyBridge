package com.nearbybridge.bluetooth

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class DeviceAdapter(
    private val showDisconnect: Boolean,
    private val onDisconnect: (BtDeviceInfo) -> Unit
) : RecyclerView.Adapter<DeviceAdapter.VH>() {

    private var items: List<BtDeviceInfo> = emptyList()

    fun submit(list: List<BtDeviceInfo>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_device, parent, false)
        return VH(v)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position], showDisconnect, onDisconnect)
    }

    class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val name: TextView = itemView.findViewById(R.id.name)
        private val address: TextView = itemView.findViewById(R.id.address)
        private val type: TextView = itemView.findViewById(R.id.type)
        private val rssi: TextView = itemView.findViewById(R.id.rssi)
        private val proximity: TextView = itemView.findViewById(R.id.proximity)
        private val conn: TextView = itemView.findViewById(R.id.conn)
        private val btn: MaterialButton = itemView.findViewById(R.id.btnDisconnect)

        fun bind(d: BtDeviceInfo, showDisconnect: Boolean, onDisconnect: (BtDeviceInfo) -> Unit) {
            val ctx = itemView.context
            name.text = d.name.ifBlank { "Unknown" }
            address.text = d.address
            type.text = d.type
            if (d.rssi != null) {
                rssi.text = ctx.getString(R.string.rssi_fmt, d.rssi)
                proximity.text = when (d.proximityLabel()) {
                    "near" -> ctx.getString(R.string.approx_near)
                    "medium" -> ctx.getString(R.string.approx_medium)
                    "far" -> ctx.getString(R.string.approx_far)
                    else -> ctx.getString(R.string.approx_unknown)
                }
            } else {
                rssi.text = "—"
                proximity.text = ctx.getString(R.string.approx_unknown)
            }
            if (d.connected) {
                conn.visibility = View.VISIBLE
                conn.text = ctx.getString(R.string.connected)
            } else {
                conn.visibility = View.GONE
            }
            if (showDisconnect && d.paired) {
                btn.visibility = View.VISIBLE
                btn.setOnClickListener { onDisconnect(d) }
            } else {
                btn.visibility = View.GONE
                btn.setOnClickListener(null)
            }
        }
    }
}
