// Archivo: AppsAdapter.kt
package com.example.minimalapp

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ViewFlipper
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.*

interface AppItemActionListener {
    fun onAppClicked(app: AppInfo)
    fun onAppInfoClicked(app: AppInfo)
    fun onUninstallClicked(app: AppInfo)
}

class AppsAdapter(
    private var allApps: List<AppInfo>,
    private val actionListener: AppItemActionListener // <-- Nuevo parámetro
) : RecyclerView.Adapter<AppsAdapter.AppViewHolder>() {

    private var filteredApps: MutableList<AppInfo> = allApps.toMutableList()
    private val adapterScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var filterJob: Job? = null

    // Variable para saber qué item está mostrando el menú
    private var expandedItemPosition: Int = -1

    // ViewHolder actualizado para incluir los nuevos elementos
    class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val viewFlipper: ViewFlipper = itemView.findViewById(R.id.view_flipper)
        val appLabel: TextView = itemView.findViewById(R.id.app_label)
        val backButton: LinearLayout = itemView.findViewById(R.id.back_button)
        val uninstallButton: LinearLayout = itemView.findViewById(R.id.uninstall_button)
        val infoButton: LinearLayout = itemView.findViewById(R.id.info_button)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = filteredApps[position]
        holder.appLabel.text = app.label

        // Lógica para mostrar la cara correcta del ViewFlipper
        if (position == expandedItemPosition) {
            holder.viewFlipper.displayedChild = 1 // Muestra el menú
        } else {
            holder.viewFlipper.displayedChild = 0 // Muestra la vista normal
        }

        // --- CORRECCIÓN: AÑADIR EL CLICK LISTENER PARA ABRIR LA APP ---
        holder.appLabel.setOnClickListener {
            // Solo lanzamos la app si no hay un menú expandido en OTRA fila.
            // Si el usuario toca una fila mientras otra tiene un menú, cerramos ese menú.
            if (expandedItemPosition != -1 && expandedItemPosition != holder.bindingAdapterPosition) {
                collapseExpandedItem()
            } else {
                // Si no hay menú abierto o es esta misma fila, lanzamos la app.
                actionListener.onAppClicked(app)
            }
        }

        // Listener para el long press
        holder.itemView.setOnLongClickListener {
            val currentPosition = holder.bindingAdapterPosition
            if (currentPosition != RecyclerView.NO_POSITION) {
                val previousExpandedPosition = expandedItemPosition
                if (expandedItemPosition == currentPosition) {
                    expandedItemPosition = -1
                } else {
                    collapseExpandedItem() // Cierra cualquier otro menú antes de abrir uno nuevo
                    expandedItemPosition = currentPosition
                }

                if (previousExpandedPosition != -1) {
                    notifyItemChanged(previousExpandedPosition)
                }
                notifyItemChanged(expandedItemPosition)
            }
            true
        }

        // Listeners para los botones del menú (no cambian)
        holder.uninstallButton.setOnClickListener {
            actionListener.onUninstallClicked(app)
            collapseExpandedItem()
        }
        holder.infoButton.setOnClickListener {
            actionListener.onAppInfoClicked(app)
            collapseExpandedItem()
        }
        holder.backButton.setOnClickListener {
            collapseExpandedItem()
        }
    }
    fun collapseExpandedItem() {
        if (expandedItemPosition != -1) {
            val positionToCollapse = expandedItemPosition
            expandedItemPosition = -1
            notifyItemChanged(positionToCollapse)
        }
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

    fun updateApps(newApps: List<AppInfo>) {
        this.allApps = newApps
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