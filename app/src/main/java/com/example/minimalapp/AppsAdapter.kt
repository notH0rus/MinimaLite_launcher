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
import android.view.animation.AnimationUtils
import java.text.Normalizer

// Extension function to remove accents
fun String.stripAccents(): String {
    val regex = "\\p{InCombiningDiacriticalMarks}+".toRegex()
    val normalized = Normalizer.normalize(this, Normalizer.Form.NFD)
    return regex.replace(normalized, "")
}

interface AppItemActionListener {
    fun onAppClicked(app: AppInfo)
    fun onAppInfoClicked(app: AppInfo)
    fun onUninstallClicked(app: AppInfo)
}

class AppsAdapter(
    private var allApps: List<AppInfo>,
    private val actionListener: AppItemActionListener
) : RecyclerView.Adapter<AppsAdapter.AppViewHolder>() {

    private var filteredApps: MutableList<AppInfo> = allApps.toMutableList()
    private val adapterScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var filterJob: Job? = null
    private var expandedItemPosition: Int = RecyclerView.NO_POSITION

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val viewFlipper: ViewFlipper = itemView.findViewById(R.id.view_flipper)
        private val appLabel: TextView = itemView.findViewById(R.id.app_label)
        private val backButton: LinearLayout = itemView.findViewById(R.id.back_button)
        private val uninstallButton: LinearLayout = itemView.findViewById(R.id.uninstall_button)
        private val infoButton: LinearLayout = itemView.findViewById(R.id.info_button)

        private var currentApp: AppInfo? = null

        fun bind(app: AppInfo) {
            currentApp = app
            appLabel.text = app.label

            // configurar animaciones solo si no están configuradas
            if (viewFlipper.inAnimation == null) {
                viewFlipper.inAnimation = AnimationUtils.loadAnimation(itemView.context, android.R.anim.fade_in)
            }
            if (viewFlipper.outAnimation == null) {
                viewFlipper.outAnimation = AnimationUtils.loadAnimation(itemView.context, android.R.anim.fade_out)
            }

            val isExpanded = bindingAdapterPosition == expandedItemPosition
            viewFlipper.displayedChild = if (isExpanded) 1 else 0

            // Limpiar listeners anteriores para evitar duplicados
            itemView.setOnClickListener(null)
            itemView.setOnLongClickListener(null)
            backButton.setOnClickListener(null)
            uninstallButton.setOnClickListener(null)
            infoButton.setOnClickListener(null)

            // Configurar nuevos listeners
            itemView.setOnClickListener {
                handleItemClick(app)
            }

            itemView.setOnLongClickListener {
                handleLongClick(bindingAdapterPosition)
                true
            }

            backButton.setOnClickListener {
                collapseExpandedItem()
            }

            uninstallButton.setOnClickListener {
                actionListener.onUninstallClicked(app)
                collapseExpandedItem()
            }

            infoButton.setOnClickListener {
                actionListener.onAppInfoClicked(app)
                collapseExpandedItem()
            }
        }

        private fun handleItemClick(app: AppInfo) {
            if (expandedItemPosition == RecyclerView.NO_POSITION) {
                // si no hay ningún item expandido ejecutar acción normal
                actionListener.onAppClicked(app)
            } else if (bindingAdapterPosition == expandedItemPosition) {
                // si se hace clic en el item que YA está expandido, colapsarlo
                collapseExpandedItem()
            } else {
                // si se hace clic en otro item mientras uno está expandido, colapsar el actual y expandir el nuevo
                val previousExpandedPosition = expandedItemPosition
                expandedItemPosition = bindingAdapterPosition

                if (previousExpandedPosition != RecyclerView.NO_POSITION) {
                    notifyItemChanged(previousExpandedPosition)
                }
                notifyItemChanged(expandedItemPosition)
            }
        }

        fun cleanup() {
            // Limpiar todos los listeners
            itemView.setOnClickListener(null)
            itemView.setOnLongClickListener(null)
            backButton.setOnClickListener(null)
            uninstallButton.setOnClickListener(null)
            infoButton.setOnClickListener(null)

            // limpiar animaciones de manera segura
            viewFlipper.clearAnimation()

            // restaurar estado normal sin animaciones
            viewFlipper.inAnimation = null
            viewFlipper.outAnimation = null
            viewFlipper.displayedChild = 0

            currentApp = null
        }
    }

    private fun handleLongClick(position: Int) {
        if (position == RecyclerView.NO_POSITION) return

        val previouslyExpandedPosition = expandedItemPosition

        if (previouslyExpandedPosition == position) {
            // si se hace long press en el mismo item expandido colapsarlo
            expandedItemPosition = RecyclerView.NO_POSITION
            notifyItemChanged(previouslyExpandedPosition)
        } else {
            // expandir el nuevo item
            expandedItemPosition = position

            // notificar cambios
            if (previouslyExpandedPosition != RecyclerView.NO_POSITION) {
                notifyItemChanged(previouslyExpandedPosition)
            }
            notifyItemChanged(expandedItemPosition)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        filteredApps.getOrNull(position)?.let { app ->
            holder.bind(app)
        }
    }

    override fun onViewRecycled(holder: AppViewHolder) {
        super.onViewRecycled(holder)
        holder.cleanup()
    }

    override fun getItemCount(): Int = filteredApps.size

    fun collapseExpandedItem() {
        if (expandedItemPosition != RecyclerView.NO_POSITION) {
            val positionToCollapse = expandedItemPosition
            expandedItemPosition = RecyclerView.NO_POSITION
            notifyItemChanged(positionToCollapse)
        }
    }

    fun filter(query: String, onFilterComplete: (List<AppInfo>) -> Unit) {
        filterJob?.cancel()
        filterJob = adapterScope.launch {
            val oldList = ArrayList(filteredApps)
            val normalizedQuery = query.stripAccents()
            val newFilteredList = if (normalizedQuery.isEmpty()) {
                allApps
            } else {
                allApps.filter { it.label.stripAccents().contains(normalizedQuery, ignoreCase = true) }
            }
            val diffResult = DiffUtil.calculateDiff(AppDiffCallback(oldList, newFilteredList))
            withContext(Dispatchers.Main) {
                // colapsar cualquier item expandido antes de filtrar
                collapseExpandedItem()
                filteredApps.clear()
                filteredApps.addAll(newFilteredList)
                diffResult.dispatchUpdatesTo(this@AppsAdapter)
                onFilterComplete(newFilteredList)
            }
        }
    }

    fun updateApps(newApps: List<AppInfo>) {
        this.allApps = newApps
        // colapsar cualquier item expandido antes de actualizar
        collapseExpandedItem()
        filter("") { }
    }

    private class AppDiffCallback(
        private val oldList: List<AppInfo>,
        private val newList: List<AppInfo>
    ) : DiffUtil.Callback() {
        override fun getOldListSize(): Int = oldList.size
        override fun getNewListSize(): Int = newList.size
        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
            oldList[oldItemPosition].packageName == newList[newItemPosition].packageName
        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
            oldList[oldItemPosition] == newList[newItemPosition]
    }
}