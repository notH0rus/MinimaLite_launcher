package com.example.minimalapp

import android.Manifest
import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity(), AppItemActionListener, WallpaperPickerFragment.WallpaperSelectionListener {

    // Vistas
    private lateinit var coordinatorLayout: CoordinatorLayout
    private lateinit var tvHour: TextView
    private lateinit var tvDate: TextView
    private lateinit var etSearchHome: EditText
    private lateinit var etSearchTop: EditText
    private lateinit var rview: RecyclerView
    private lateinit var scrimView: View
    private lateinit var fabMic: FloatingActionButton

    // Datos y Lógica
    private lateinit var appsAdapter: AppsAdapter
    private var allApps = listOf<AppInfo>()
    private var isSearchViewVisible = false

    // Componentes de Android
    private lateinit var onBackPressedCallback: OnBackPressedCallback
    private lateinit var gestureDetector: GestureDetector
    private lateinit var refreshReceiver: BroadcastReceiver
    private lateinit var galleryLauncher: ActivityResultLauncher<Intent>

    // Reconocimiento de voz
    private var speechRecognizer: SpeechRecognizer? = null
    private lateinit var requestPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        initGalleryLauncher()
        setupPermissionLauncher()
        setContentView(R.layout.activity_main)

        initViews()
        setupWindowInsets()
        setupRecyclerView()
        setupListeners()
        setupOnBackPressedHandler()
        setupGestureDetection()
        startClock()
        loadInstalledApps()
    }

    private fun setupWindowInsets() {
        val fabOriginalMargin = (fabMic.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
        ViewCompat.setOnApplyWindowInsetsListener(coordinatorLayout) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())

            fabMic.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                bottomMargin = fabOriginalMargin + insets.bottom
            }
            windowInsets
        }
    }

    private fun setupPermissionLauncher() {
        requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) {
                initSpeechRecognizer()
                startListening()
            } else {
                Toast.makeText(this, "El permiso para usar el micrófono es necesario para la búsqueda por voz", Toast.LENGTH_SHORT).show()
            }
        }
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
        refreshReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AppUpdateReceiver.ACTION_REFRESH_APPS) {
                    loadInstalledApps()
                }
            }
        }
        val intentFilter = IntentFilter(AppUpdateReceiver.ACTION_REFRESH_APPS)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(refreshReceiver, intentFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(refreshReceiver, intentFilter)
        }
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(refreshReceiver)
        stopListening()
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
    }

    private fun initGalleryLauncher() {
        galleryLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data?.data?.let { imageUri ->
                    setWallpaperFromUri(imageUri)
                }
            }
        }
    }

    private fun initViews() {
        coordinatorLayout = findViewById(R.id.coordinator_layout)
        tvHour = findViewById(R.id.tvHour)
        tvDate = findViewById(R.id.tvDate)
        etSearchHome = findViewById(R.id.etSearchHome)
        etSearchTop = findViewById(R.id.etSearchTop)
        rview = findViewById(R.id.rview)
        scrimView = findViewById(R.id.scrim_view)
        fabMic = findViewById(R.id.fab_mic)
    }

    private fun setupRecyclerView() {
        appsAdapter = AppsAdapter(emptyList(), this)
        rview.layoutManager = LinearLayoutManager(this)
        rview.adapter = appsAdapter
    }

    private fun setupListeners() {
        etSearchHome.setOnClickListener { toggleSearchView(true) }
        fabMic.setOnClickListener { startListening() }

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
            stopListening()
        }
        isSearchViewVisible = show
        val animationDuration = 200L

        if (show) {
            etSearchHome.animate().alpha(0f).setDuration(animationDuration).withEndAction { etSearchHome.visibility = View.GONE }.start()
            tvHour.animate().alpha(0f).setDuration(animationDuration).withEndAction { tvHour.visibility = View.GONE }.start()
            tvDate.animate().alpha(0f).setDuration(animationDuration).withEndAction { tvDate.visibility = View.GONE }.start()

            scrimView.alpha = 0f
            scrimView.visibility = View.VISIBLE
            scrimView.animate().alpha(1f).setDuration(animationDuration).start()

            etSearchTop.alpha = 0f
            rview.alpha = 0f
            fabMic.alpha = 0f
            etSearchTop.visibility = View.VISIBLE
            rview.visibility = View.VISIBLE
            fabMic.visibility = View.VISIBLE
            etSearchTop.animate().alpha(1f).setDuration(animationDuration).start()
            rview.animate().alpha(1f).setDuration(animationDuration).start()
            fabMic.animate().alpha(1f).setDuration(animationDuration).start()

            etSearchTop.requestFocus()
            showKeyboard(etSearchTop)

        } else {
            hideKeyboard(etSearchTop)

            scrimView.animate().alpha(0f).setDuration(animationDuration).withEndAction { scrimView.visibility = View.GONE }.start()

            etSearchTop.animate().alpha(0f).setDuration(animationDuration).withEndAction {
                etSearchTop.visibility = View.GONE
                etSearchTop.text.clear()
            }.start()
            rview.animate().alpha(0f).setDuration(animationDuration).withEndAction { rview.visibility = View.GONE }.start()
            fabMic.animate().alpha(0f).setDuration(animationDuration).withEndAction { fabMic.visibility = View.GONE }.start()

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
            } catch (_: IOException) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Error al cambiar el fondo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onSelectFromGalleryClicked() {
        val intent = Intent(Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        galleryLauncher.launch(intent)
    }

    private fun setWallpaperFromUri(imageUri: Uri) {
        val wallpaperManager = WallpaperManager.getInstance(this)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputStream = contentResolver.openInputStream(imageUri)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                wallpaperManager.setBitmap(bitmap)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Fondo de pantalla actualizado", Toast.LENGTH_SHORT).show()
                }
            } catch (_: IOException) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Error al establecer el fondo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showWallpaperPicker() {
        val wallpaperPicker = WallpaperPickerFragment()
        wallpaperPicker.show(supportFragmentManager, "WallpaperPicker")
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Reconocimiento de voz no disponible", Toast.LENGTH_SHORT).show()
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {}

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (matches != null && matches.isNotEmpty()) {
                    val searchQuery = matches[0]
                    etSearchTop.setText(searchQuery)
                    etSearchTop.setSelection(searchQuery.length)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun createRecognizerIntent(): Intent {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        return intent
    }

    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (speechRecognizer == null) {
                initSpeechRecognizer()
            }
            speechRecognizer?.startListening(createRecognizerIntent())
        } else {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun stopListening() {
        speechRecognizer?.stopListening()
    }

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
}