package com.example.minimalapp

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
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

    // vistas de Home
    private lateinit var tvHour: TextView
    private lateinit var tvDate: TextView
    private lateinit var etSearchHome: EditText

    // vistas de la busqueda
    private lateinit var etSearchTop: EditText
    private lateinit var rview: RecyclerView

    private lateinit var appsAdapter: AppsAdapter
    private var allApps = listOf<AppInfo>()
    private lateinit var onBackPressedCallback: OnBackPressedCallback

    // variable para controlar el estado de la UI
    private var isSearchViewVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // inicializar vistas
        initViews()

        // configurar listeners
        setupListeners()

        setupOnBackPressedHandler()

        // actualizar hora y fecha
        startClock()

        // cargar la lista de aplicaciones
        loadInstalledApps()
    }
    override fun onResume() {
        super.onResume()
        updateTime()
        // Si la app vuelve a primer plano y la vista de búsqueda estaba visible,
        // la cerramos para volver siempre al estado inicial.
        if (isSearchViewVisible) {
            toggleSearchView(false)
        }
    }
    private fun initViews() {
        // vistas Home
        tvHour = findViewById(R.id.tvHour)
        tvDate = findViewById(R.id.tvDate)
        etSearchHome = findViewById(R.id.etSearchHome)

        // vistas busqueda
        etSearchTop = findViewById(R.id.etSearchTop)
        rview = findViewById(R.id.rview)
    }

    private fun setupListeners() {
        etSearchHome.setOnClickListener {
            toggleSearchView(true)
        }

        etSearchTop.addTextChangedListener { text ->
            val query = text.toString()

            // Llamamos a filter y le pasamos un bloque de código (lambda)
            // que se ejecutará CUANDO el filtro termine.
            appsAdapter.filter(query) { filteredList ->
                // Este código se ejecuta en el momento correcto,
                // después de que el filtro asíncrono haya terminado.

                // si hay exactamente 1 resultado Y el usuario ha escrito algo...
                if (filteredList.size == 1 && query.isNotEmpty()) {
                    // Obtenemos esa única app directamente de la lista que nos pasaron.
                    val appToLaunch = filteredList.first()
                    launchApp(appToLaunch)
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
                delay(60000) // actualizar cada minuto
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

        if (show) {
            // mostrar vista de busqueda
            tvHour.visibility = View.GONE
            tvDate.visibility = View.GONE
            etSearchHome.visibility = View.GONE

            etSearchTop.visibility = View.VISIBLE
            rview.visibility = View.VISIBLE

            // poner el foco y mostrar teclado
            etSearchTop.requestFocus()
            showKeyboard(etSearchTop)
        } else {
            // mostrar vista home
            tvHour.visibility = View.VISIBLE
            tvDate.visibility = View.VISIBLE
            etSearchHome.visibility = View.VISIBLE

            etSearchTop.visibility = View.GONE
            rview.visibility = View.GONE

            // limpiar busqueda y esconder teclado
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

    // Controlar el botón atras en home
    private fun setupOnBackPressedHandler() {
        onBackPressedCallback = object : OnBackPressedCallback(true) {
            @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            override fun handleOnBackPressed() {
                if (isSearchViewVisible) {
                    // Si la busqueda está visible, la ocultamos (con la animación de fade)
                    toggleSearchView(false)
                } else {
                    // si estamos en home
                    //Le decimos a la actividad que no use ninguna animación para la transición pendiente
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                }
            }
        }
        // añade el callback al dispatcher
        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)
    }
}