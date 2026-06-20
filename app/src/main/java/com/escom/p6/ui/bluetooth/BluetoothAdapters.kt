package com.escom.p6.ui.bluetooth

import android.bluetooth.BluetoothDevice
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.escom.p6.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ──────── Modelo de registro de transferencia ────────
data class TransferRecord(
    val fileName: String,
    val fileSize: Long,
    val status: Status,
    val timestamp: Long = System.currentTimeMillis()
) {
    enum class Status { SENT, RECEIVED, FAILED, CANCELLED }

    fun statusEmoji() = when (status) {
        Status.SENT      -> "📤"
        Status.RECEIVED  -> "📥"
        Status.FAILED    -> "❌"
        Status.CANCELLED -> "🚫"
    }

    fun statusLabel() = when (status) {
        Status.SENT      -> "Enviado"
        Status.RECEIVED  -> "Recibido"
        Status.FAILED    -> "Fallido"
        Status.CANCELLED -> "Cancelado"
    }

    fun formattedSize(): String = when {
        fileSize < 1024         -> "$fileSize B"
        fileSize < 1024 * 1024  -> "${"%.1f".format(fileSize / 1024f)} KB"
        else                    -> "${"%.1f".format(fileSize / (1024f * 1024f))} MB"
    }
}

// ──────── Adaptador de historial ────────
class TransferHistoryAdapter(
    private val records: List<TransferRecord>
) : RecyclerView.Adapter<TransferHistoryAdapter.ViewHolder>() {

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvEmoji:  TextView = view.findViewById(R.id.tvTransferEmoji)
        val tvName:   TextView = view.findViewById(R.id.tvTransferName)
        val tvDetail: TextView = view.findViewById(R.id.tvTransferDetail)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_transfer, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val record = records[position]
        holder.tvEmoji.text = record.statusEmoji()
        holder.tvName.text  = record.fileName
        val sdf = SimpleDateFormat("HH:mm dd/MM", Locale.getDefault())
        holder.tvDetail.text = "${record.statusLabel()} · ${record.formattedSize()} · ${sdf.format(Date(record.timestamp))}"
    }

    override fun getItemCount() = records.size
}

// ──────── Adaptador de dispositivos BT ────────
class DeviceAdapter(
    private val onDeviceClick: (BluetoothDevice) -> Unit
) : RecyclerView.Adapter<DeviceAdapter.ViewHolder>() {

    private val devices = mutableListOf<BluetoothDevice>()

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName:    TextView = view.findViewById(R.id.tvDeviceName)
        val tvAddress: TextView = view.findViewById(R.id.tvDeviceAddress)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_device, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val device = devices[position]
        holder.tvName.text    = device.name ?: "Dispositivo desconocido"
        holder.tvAddress.text = device.address
        holder.itemView.setOnClickListener { onDeviceClick(device) }
    }

    override fun getItemCount() = devices.size

    fun addDevice(device: BluetoothDevice) {
        if (devices.none { it.address == device.address }) {
            devices.add(device)
            notifyItemInserted(devices.size - 1)
        }
    }

    fun clearDevices() {
        val size = devices.size
        devices.clear()
        notifyItemRangeRemoved(0, size)
    }
}
