package com.example.minimalapp

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class WallpaperPickerFragment : BottomSheetDialogFragment() {

    // Interfaz para comunicar la selección a la MainActivity
    interface WallpaperSelectionListener {
        fun onWallpaperSelected(wallpaperResId: Int)
        fun onSelectFromGalleryClicked()
    }

    private var listener: WallpaperSelectionListener? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_wallpaper_picker, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Asignamos el listener (MainActivity)
        if (context is WallpaperSelectionListener) {
            listener = context as WallpaperSelectionListener
        }

        val galleryButton: Button = view.findViewById(R.id.gallery_button)
        galleryButton.setOnClickListener {
            listener?.onSelectFromGalleryClicked()
            dismiss()
        }

        val recyclerView: RecyclerView = view.findViewById(R.id.wallpapers_recycler_view)
        recyclerView.layoutManager = GridLayoutManager(context, 2) // Cuadrícula de 2 columnas

        // Aquí creamos la lista de nuestros fondos de pantalla
        val wallpaperList = listOf(
            R.drawable.wallpaper_1,
            R.drawable.wallpaper_2,
            R.drawable.wallpaper_3 // Añade aquí los IDs de tus imágenes
        )

        recyclerView.adapter = WallpaperAdapter(wallpaperList) { selectedWallpaperId ->
            listener?.onWallpaperSelected(selectedWallpaperId)
            dismiss() // Cierra el panel después de seleccionar
        }
    }
}