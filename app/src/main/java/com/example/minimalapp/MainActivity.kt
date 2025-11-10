package com.example.minimalapp

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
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
import java.util.*
import android.content.BroadcastReceiver
import android.content.Context
import android.graphics.BitmapFactory
import android.widget.Toast

class MainActivity : AppCompatActivity(), AppItemActionListener, WallpaperPickerFragment.WallpaperSelectionListener {

    // vistas
    private lateinit var tvHour: TextView
    private lateinit var tvDate: TextView
    private lateinit var etSearchHome: EditText
    private lateinit var etSearchTop: EditText
    private lateinit var rview: RecyclerView

    // datos y Lógica
    private lateinit var appsAdapter: AppsAdapter
    private var allApps = listOf<AppInfo>()
    private var isSearchViewVisible = false

    // componentes de Android
    private lateinit var onBackPressedCallback: OnBackPressedCallback
    private lateinit var gestureDetector: GestureDetector
    private lateinit var appUpdateReceiver: AppUpdateReceiver

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupRecyclerView()
        setupListeners()
        setupOnBackPressedHandler()
        setupGestureDetection()
        startClock()
        loadInstalledApps()
    }

    override fun onResume() {
        super.onResume()
        updateTime()
        if (isSearchViewVisible) {
            toggleSearchView(false)
        }
    }
    override fun onStart() {
        super.onStart()
        // preparamos el receiver y el filtro de intenciones
        appUpdateReceiver = AppUpdateReceiver()
        val intentFilter = IntentFilter().apply {
            // escucha paquetes añadidos y eliminados
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            // se especifica el "data scheme"
            addDataScheme("package")
        }
        // se registra el receiver para que empiece a escuchar
        registerReceiver(appUpdateReceiver, intentFilter)
    }

    override fun onStop() {
        super.onStop()
        // desregistramos el receiver para evitar fugas de memoria
        unregisterReceiver(appUpdateReceiver)
    }

    private fun initViews() {
        tvHour = findViewById(R.id.tvHour)
        tvDate = findViewById(R.id.tvDate)
        etSearchHome = findViewById(R.id.etSearchHome)
        etSearchTop = findViewById(R.id.etSearchTop)
        rview = findViewById(R.id.rview)
    }

    private fun setupRecyclerView() {
        appsAdapter = AppsAdapter(emptyList(), this)
        rview.layoutManager = LinearLayoutManager(this)
        rview.adapter = appsAdapter
    }

    private fun setupListeners() {
        etSearchHome.setOnClickListener { toggleSearchView(true) }
        etSearchTop.addTextChangedListener { text ->
            val query = text.toString()
            appsAdapter.filter(query) { filteredList ->
                if (filteredList.size == 1 && query.isNotEmpty()) {
                    val appToLaunch = filteredList.first()
                    launchApp(appToLaunch)
                }
            }
        }
    }

    private fun setupOnBackPressedHandler() {
        onBackPressedCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isSearchViewVisible) {
                    toggleSearchView(false)
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                    } else {
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestureDetection() {
        gestureDetector = GestureDetector(this, MyGestureListener())
        val mainView = findViewById<View>(R.id.main)
        mainView.setOnTouchListener { _, event ->
            if (!isSearchViewVisible) {
                return@setOnTouchListener gestureDetector.onTouchEvent(event)
            }
            return@setOnTouchListener false
        }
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
            }.sortedBy { it.label.lowercase(Locale.ROOT) }
            withContext(Dispatchers.Main) {
                allApps = apps
                appsAdapter.updateApps(allApps)
                appsAdapter.collapseExpandedItem()
            }
        }
    }

    private fun toggleSearchView(show: Boolean) {
        if (isSearchViewVisible == show) return
        if (!show) {
            appsAdapter.collapseExpandedItem()
        }
        isSearchViewVisible = show
        val animationDuration = 200L
        if (show) {
            etSearchHome.animate().alpha(0f).setDuration(animationDuration).withEndAction { etSearchHome.visibility = View.GONE }.start()
            tvHour.animate().alpha(0f).setDuration(animationDuration).withEndAction { tvHour.visibility = View.GONE }.start()
            tvDate.animate().alpha(0f).setDuration(animationDuration).withEndAction { tvDate.visibility = View.GONE }.start()
            etSearchTop.alpha = 0f
            rview.alpha = 0f
            etSearchTop.visibility = View.VISIBLE
            rview.visibility = View.VISIBLE
            etSearchTop.animate().alpha(1f).setDuration(animationDuration).start()
            rview.animate().alpha(1f).setDuration(animationDuration).start()
            etSearchTop.requestFocus()
            showKeyboard(etSearchTop)
        } else {
            hideKeyboard(etSearchTop)
            etSearchTop.animate().alpha(0f).setDuration(animationDuration).withEndAction {
                etSearchTop.visibility = View.GONE
                etSearchTop.text.clear()
            }.start()
            rview.animate().alpha(0f).setDuration(animationDuration).withEndAction { rview.visibility = View.GONE }.start()
            etSearchHome.alpha = 0f
            tvHour.alpha = 0f
            tvDate.alpha = 0f
            etSearchHome.visibility = View.VISIBLE
            tvHour.visibility = View.VISIBLE
            tvDate.visibility = View.VISIBLE
            etSearchHome.animate().alpha(1f).setDuration(animationDuration).start()
            tvHour.animate().alpha(1f).setDuration(animationDuration).start()
            tvDate.animate().alpha(1f).setDuration(animationDuration).start()
        }
    }

    private fun startClock() {
        lifecycleScope.launch {
            while (true) {
                updateTime()
                delay(60000)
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

    private fun launchApp(app: AppInfo) {
        val intent = packageManager.getLaunchIntentForPackage(app.packageName)
        intent?.let {
            startActivity(it)
            toggleSearchView(false)
        }
    }

    private fun openCamera() {
        val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
        }
    }

    private fun openPhoneApp() {
        val intent = Intent(Intent.ACTION_DIAL)
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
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

    override fun onAppInfoClicked(app: AppInfo) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        intent.data = Uri.fromParts("package", app.packageName, null)
        startActivity(intent)
    }

    override fun onUninstallClicked(app: AppInfo) {
        val intent = Intent(Intent.ACTION_DELETE)
        intent.data = Uri.fromParts("package", app.packageName, null)
        startActivity(intent)
    }

    override fun onAppClicked(app: AppInfo) {
        launchApp(app)
    }

    override fun onWallpaperSelected(wallpaperResId: Int) {
        val wallpaperManager = WallpaperManager.getInstance(this)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bitmap = BitmapFactory.decodeResource(resources, wallpaperResId)
                wallpaperManager.setBitmap(bitmap)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Fondo de pantalla actualizado", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Error al cambiar el fondo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showWallpaperPicker() {
        val wallpaperPicker = WallpaperPickerFragment()
        wallpaperPicker.show(supportFragmentManager, "WallpaperPicker")
    }
    // clase interna para gestos
    private inner class MyGestureListener : GestureDetector.SimpleOnGestureListener() {
        private val swipeThreshold = 100
        private val swipeVelocityThreshold = 100
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (e1 == null) return false
            val diffX = e2.x - e1.x
            val diffY = e2.y - e1.y
            if (kotlin.math.abs(diffX) > kotlin.math.abs(diffY)) {
                if (kotlin.math.abs(diffX) > swipeThreshold && kotlin.math.abs(velocityX) > swipeVelocityThreshold) {
                    if (diffX > 0) onSwipeRight() else onSwipeLeft()
                    return true
                }
            } else {
                if (kotlin.math.abs(diffY) > swipeThreshold && kotlin.math.abs(velocityY) > swipeVelocityThreshold) {
                    if (diffY < 0) onSwipeDown()
                    return true
                }
            }
            return false
        }
        override fun onLongPress(e: MotionEvent) {
            if (!isSearchViewVisible) {
                showWallpaperPicker()
            }
        }
        private fun onSwipeDown() { if (!isSearchViewVisible) toggleSearchView(true) }
        private fun onSwipeLeft() { openCamera() }
        private fun onSwipeRight() { openPhoneApp() }
    }
    //  clase para actualizar apps
    private inner class AppUpdateReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // cuando se recibe un anuncio de que alguna app se instalo o desinstalo
            loadInstalledApps()
        }
    }

}