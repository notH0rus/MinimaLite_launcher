package com.example.minimalapp

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    // Vistas de la Home
    private lateinit var tvHour: TextView
    private lateinit var tvDate: TextView
    private lateinit var etSearchHome: EditText

    // Vistas de la Busqueda
    private lateinit var etSearchTop: EditText
    private lateinit var rview: RecyclerView

    private lateinit var appsAdapter: AppsAdapter
    private var allApps = listOf<AppInfo>()
    private lateinit var onBackPressedCallback: OnBackPressedCallback

    // Variable para controlar el estado de la UI
    private var isSearchViewVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Inicializar vistas
        initViews()

        // Configurar listeners
        setupListeners()

        setupOnBackPressedHandler()

        // Actualizar hora y fecha
        startClock()

        // Cargar la lista de aplicaciones
        loadInstalledApps()
    }

    private fun initViews() {
        // Vistas Home
        tvHour = findViewById(R.id.tvHour)
        tvDate = findViewById(R.id.tvDate)
        etSearchHome = findViewById(R.id.etSearchHome)

        // Vistas Búsqueda
        etSearchTop = findViewById(R.id.etSearchTop)
        rview = findViewById(R.id.rview)
    }

    private fun setupListeners() {
        // Listener para mostrar la vista de busqueda
        etSearchHome.setOnClickListener {
            toggleSearchView(true)
        }

        etSearchTop.addTextChangedListener { text ->

            val query = text.toString()
            appsAdapter.filter(query)

            val resultCount = appsAdapter.getFilteredItemCount()

            // Si hay exactamente 1 resultado Y el usuario ha escrito
            if (resultCount == 1 && query.isNotEmpty()) {
                // Obtenemos esa única app
                appsAdapter.getFirstFilteredItem()?.let { appToLaunch ->
                    // La lanzamos usando la función que ya teniamos
                    launchApp(appToLaunch)
                    // Ocultamos la vista de buscar para volver a la home
                    toggleSearchView(false)
                }
            }
        }
    }

    private fun launchApp(app: AppInfo) {
        val intent = packageManager.getLaunchIntentForPackage(app.packageName)
        intent?.let { startActivity(it) }
    }

    private fun startClock() {
        lifecycleScope.launch {
            while (true) {
                updateTime()
                delay(60000) // Actualiza cada minuto
            }
        }
    }

    private fun updateTime() {
        val currentTime = System.currentTimeMillis()
        val timeText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(currentTime)
        val dateText = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(currentTime)
        tvHour.text = timeText
        tvDate.text = dateText
    }

    private fun loadInstalledApps() {
        lifecycleScope.launch(Dispatchers.IO) {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolveInfos = pm.queryIntentActivities(intent, 0)

            val apps = resolveInfos.map { resolveInfo ->
                AppInfo(
                    label = resolveInfo.loadLabel(pm).toString(),
                    packageName = resolveInfo.activityInfo.packageName
                )
            }.sortedBy { it.label.lowercase() }

            withContext(Dispatchers.Main) {
                allApps = apps
                setupRecyclerView()
            }
        }
    }

    private fun setupRecyclerView() {
        appsAdapter = AppsAdapter(allApps) { app ->
            val intent = packageManager.getLaunchIntentForPackage(app.packageName)
            intent?.let { startActivity(it) }
        }
        rview.layoutManager = LinearLayoutManager(this)
        rview.adapter = appsAdapter
    }
    private fun toggleSearchView(show: Boolean) {

        isSearchViewVisible = show
        onBackPressedCallback.isEnabled = show

        if (show) {
            // Mostrar vista de busqueda
            tvHour.visibility = View.GONE
            tvDate.visibility = View.GONE
            etSearchHome.visibility = View.GONE

            etSearchTop.visibility = View.VISIBLE
            rview.visibility = View.VISIBLE

            // Poner el foco y mostrar teclado
            etSearchTop.requestFocus()
            showKeyboard(etSearchTop)
        } else {
            // Mostrar vista home
            tvHour.visibility = View.VISIBLE
            tvDate.visibility = View.VISIBLE
            etSearchHome.visibility = View.VISIBLE

            etSearchTop.visibility = View.GONE
            rview.visibility = View.GONE

            // Limpiar busqueda y esconder teclado
            etSearchTop.text.clear()
            hideKeyboard(etSearchTop)
        }
    }

    private fun showKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    // Controlar el botón "Atras"
    private fun setupOnBackPressedHandler() {
        onBackPressedCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                // Esta funcion solo será llamada si el callback está habilitado
                // Nuestra logica es que solo estará habilitado si la busqueda está visible
                // Por lo tanto, la única acción posible es volver a la home
                toggleSearchView(false)
            }
        }
        // Añade el callback al dispatcher
        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)
    }
}