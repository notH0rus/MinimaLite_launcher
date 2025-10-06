// Archivo: AppsAdapter.kt
package com.example.minimalapp

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppsAdapter(
    // lista original de todas las apps
    private val allApps: List<AppInfo>,
    private val clickListener: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppsAdapter.AppViewHolder>() {

    // lista que se muestra actualmente en la pantalla

    private val adapterScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var filterjob: Job? = null
    private var filteredApps: MutableList<AppInfo> = allApps.toMutableList()
    // --- ViewHolder no cambia ---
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
        filterjob?.cancel()

        filterjob = adapterScope.launch {
            val oldList = ArrayList(filteredApps)
            val newFilteredList = if (query.isEmpty()){
                allApps
            } else {
                allApps.filter {
                    it.label.contains(query, ignoreCase = true)
                }
            }

            val diffCallback = AppDiffCallback(oldList, newFilteredList)
            val diffResult = DiffUtil.calculateDiff(diffCallback)

            withContext(Dispatchers.Main){
                filteredApps.clear()
                filteredApps.addAll(newFilteredList)
                diffResult.dispatchUpdatesTo(this@AppsAdapter)
                onFilterComplete(newFilteredList)
            }
        }
    }

    //Clase para diffUtil
    private class AppDiffCallback(
        private val oldList: List<AppInfo>,
        private val newList: List<AppInfo>
    ) : DiffUtil.Callback() {

        override fun getOldListSize(): Int = oldList.size
        override fun getNewListSize(): Int = newList.size

        // Comprueba si dos elementos son la "misma" entidad (usamos packageName como ID único)
        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            return oldList[oldItemPosition].packageName == newList[newItemPosition].packageName
        }

        // Comprueba si el contenido de un elemento ha cambiado (el nombre podría cambiar, aunque es raro)
        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            return oldList[oldItemPosition] == newList[newItemPosition]
        }
    }
}