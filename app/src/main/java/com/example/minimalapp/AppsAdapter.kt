// Archivo: AppsAdapter.kt
package com.example.minimalapp

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

class AppsAdapter(
    // La lista original de todas las apps. Nunca cambia.
    private val allApps: List<AppInfo>,
    private val clickListener: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppsAdapter.AppViewHolder>() {

    // La lista que se muestra actualmente en la pantalla. Esta lista SÍ cambia con el filtrado.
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

    /**
     *  NUEVA FUNCIÓN DE FILTRADO MEJORADA
     *  Esta función ahora usa DiffUtil para actualizar la lista de forma eficiente.
     */
    fun filter(query: String) {
        // Creamos una nueva lista con los resultados del filtro
        val newFilteredList = if (query.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.contains(query, ignoreCase = true)
            }
        }

        // Usamos DiffUtil para calcular las diferencias entre la lista antigua y la nueva
        val diffCallback = AppDiffCallback(this.filteredApps, newFilteredList)
        val diffResult = DiffUtil.calculateDiff(diffCallback)

        // Actualizamos la lista interna del adaptador
        this.filteredApps.clear()
        this.filteredApps.addAll(newFilteredList)

        // Aplicamos los cambios al RecyclerView. Esto animará las inserciones/eliminaciones.
        // ¡Esto reemplaza a notifyDataSetChanged()!
        diffResult.dispatchUpdatesTo(this)
    }

    /**
     *  NUEVAS FUNCIONES PARA LA LÓGICA DE AUTO-LANZAMIENTO
     *  Estas funciones permiten a MainActivity obtener información sobre la lista filtrada.
     */
    fun getFilteredItemCount(): Int {
        return filteredApps.size
    }

    fun getFirstFilteredItem(): AppInfo? {
        return filteredApps.firstOrNull()
    }

    /**
     *  CLASE INTERNA PARA DiffUtil
     *  Esta clase le dice a DiffUtil cómo comparar los elementos de nuestra lista de apps.
     */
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