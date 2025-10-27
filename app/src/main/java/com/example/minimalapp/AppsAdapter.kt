// Archivo: AppsAdapter.kt
package com.example.minimalapp

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.*

class AppsAdapter(
    private var allApps: List<AppInfo>, // CORRECCIÓN: Cambiado de 'val' a 'var'
    private val clickListener: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppsAdapter.AppViewHolder>() {

    private var filteredApps: MutableList<AppInfo> = allApps.toMutableList()
    private val adapterScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var filterJob: Job? = null

    class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val appLabel: TextView = itemView.findViewById(R.id.app_label)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = filteredApps[position]
        holder.appLabel.text = app.label
        holder.itemView.setOnClickListener { clickListener(app) }
    }

    override fun getItemCount(): Int = filteredApps.size

    fun filter(query: String, onFilterComplete: (List<AppInfo>) -> Unit) {
        filterJob?.cancel()
        filterJob = adapterScope.launch {
            val oldList = ArrayList(filteredApps)
            val newFilteredList = if (query.isEmpty()) {
                allApps
            } else {
                allApps.filter { it.label.contains(query, ignoreCase = true) }
            }
            val diffResult = DiffUtil.calculateDiff(AppDiffCallback(oldList, newFilteredList))
            withContext(Dispatchers.Main) {
                filteredApps.clear()
                filteredApps.addAll(newFilteredList)
                diffResult.dispatchUpdatesTo(this@AppsAdapter)
                onFilterComplete(newFilteredList)
            }
        }
    }

    // CORRECCIÓN: La función 'updateApps' que faltaba ha sido añadida.
    fun updateApps(newApps: List<AppInfo>) {
        this.allApps = newApps
        // Llama a filter con una query vacía para popular la lista inicial
        // con la nueva lista completa.
        filter("") { /* No se necesita acción en el callback aquí */ }
    }

    private class AppDiffCallback(
        private val oldList: List<AppInfo>,
        private val newList: List<AppInfo>
    ) : DiffUtil.Callback() {
        override fun getOldListSize(): Int = oldList.size
        override fun getNewListSize(): Int = newList.size
        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            return oldList[oldItemPosition].packageName == newList[newItemPosition].packageName
        }
        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            return oldList[oldItemPosition] == newList[newItemPosition]
        }
    }
}