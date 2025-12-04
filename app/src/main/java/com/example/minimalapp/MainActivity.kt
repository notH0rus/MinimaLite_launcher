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
import android.graphics.Color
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
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

@Suppress("DEPRECATION")
class MainActivity : AppCompatActivity(), AppItemActionListener, WallpaperPickerFragment.WallpaperSelectionListener, RecognitionListener {

    // Vistas Principales
    private lateinit var tvHour: TextView
    private lateinit var tvDate: TextView
    private lateinit var etSearchHome: EditText
    private lateinit var etSearchTop: EditText
    private lateinit var rview: RecyclerView
    private lateinit var scrimView: View
    private lateinit var searchBarTopContainer: FrameLayout
    private lateinit var ivMic: ImageButton
    private lateinit var ivClearText: ImageButton

    // --- VISTAS DE MUSICA ---
    private lateinit var musicContainer: ViewGroup // Contenedor principal
    private lateinit var tvMusicTitle: TextView
    private lateinit var tvMusicArtist: TextView
    private lateinit var btnToggleMusicSize: ImageButton // Flechita

    // Controles GRANDES (Expandido)
    private lateinit var controlsLayout: LinearLayout
    private lateinit var btnPrev: ImageButton
    private lateinit var btnPlayPause: ImageButton
    private lateinit var btnNext: ImageButton

    // Controles MINI (Retraído)
    private lateinit var miniControlsLayout: LinearLayout
    private lateinit var btnPrevMini: ImageButton
    private lateinit var btnPlayPauseMini: ImageButton
    private lateinit var btnNextMini: ImageButton

    // Datos y Estado
    private lateinit var appsAdapter: AppsAdapter
    private var allApps = listOf<AppInfo>()
    private var isSearchViewVisible = false
    private var isReturningFromAppAction = false
    private var hasAskedForPermission = false

    // Estado de la Música
    private var isMusicCollapsed = false
    private var currentSongTitle = ""
    private var currentSongArtist = ""

    // Componentes del Sistema
    private lateinit var onBackPressedCallback: OnBackPressedCallback
    private lateinit var gestureDetector: GestureDetector
    private lateinit var refreshReceiver: BroadcastReceiver
    private lateinit var musicReceiver: BroadcastReceiver
    private lateinit var galleryLauncher: ActivityResultLauncher<Intent>
    private var speechRecognizer: SpeechRecognizer? = null
    private lateinit var requestPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupEdgeToEdge()
        initGalleryLauncher()
        setContentView(R.layout.activity_main)

        initViews()
        setupRecyclerView()
        setupListeners()
        setupOnBackPressedHandler()
        setupGestureDetection()
        setupWindowInsets()
        startClock()
        loadInstalledApps()
        setupSpeechRecognition()
    }

    private fun setupEdgeToEdge() {
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    override fun onResume() {
        super.onResume()
        updateTime()
        loadInstalledApps()
        if (isReturningFromAppAction) {
            isReturningFromAppAction = false
            return
        }
        if (isSearchViewVisible) {
            toggleSearchView(false)
        }
        if (!hasNotificationPermission() && !hasAskedForPermission) {
            askForNotificationPermission()
        }

        // Forzar actualización inmediata al volver al launcher
        sendMusicCommand("refresh_info")
    }

    private fun hasNotificationPermission(): Boolean {
        val enabledListeners = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return enabledListeners != null && enabledListeners.contains(packageName)
    }

    private fun askForNotificationPermission() {
        hasAskedForPermission = true
        val message = try { getString(R.string.msg_enable_notification_access) } catch(e: Exception) { "Habilita notificaciones para controlar la música" }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (e: Exception) {}
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onStart() {
        super.onStart()

        // Receiver APPS
        refreshReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AppUpdateReceiver.ACTION_REFRESH_APPS) {
                    loadInstalledApps()
                }
            }
        }

        // Receiver MUSICA
        musicReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val hasData = intent?.getBooleanExtra("hasData", false) ?: false
                val isPlaying = intent?.getBooleanExtra("isPlaying", false) ?: false

                // 1. Actualizar icono Play/Pause en AMBOS grupos de botones
                if (isPlaying) {
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)
                    btnPlayPauseMini.setImageResource(android.R.drawable.ic_media_pause)
                } else {
                    btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
                    btnPlayPauseMini.setImageResource(android.R.drawable.ic_media_play)
                }

                // 2. Mostrar u Ocultar widget
                if (hasData) {
                    currentSongTitle = intent?.getStringExtra("title") ?: ""
                    currentSongArtist = intent?.getStringExtra("artist") ?: ""

                    // Actualizamos la UI (Esto decide si mostrar controles grandes o minis)
                    updateMusicUIState()

                    // Animación de entrada si estaba oculto
                    if (musicContainer.visibility != View.VISIBLE) {
                        musicContainer.alpha = 0f
                        musicContainer.visibility = View.VISIBLE
                        musicContainer.animate().alpha(1f).setDuration(300).start()
                    }
                } else {
                    // Animación de salida
                    if (musicContainer.visibility == View.VISIBLE) {
                        musicContainer.animate().alpha(0f).setDuration(300).withEndAction {
                            musicContainer.visibility = View.GONE
                        }.start()
                    }
                }
            }
        }

        val appFilter = IntentFilter(AppUpdateReceiver.ACTION_REFRESH_APPS)
        val musicFilter = IntentFilter("com.example.minimalapp.MUSIC_UPDATE")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(refreshReceiver, appFilter, RECEIVER_NOT_EXPORTED)
            registerReceiver(musicReceiver, musicFilter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(refreshReceiver, appFilter)
            registerReceiver(musicReceiver, musicFilter)
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            unregisterReceiver(refreshReceiver)
            unregisterReceiver(musicReceiver)
        } catch (e: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecognizer?.destroy()
    }

    private fun initGalleryLauncher() {
        galleryLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data?.data?.let { setWallpaperFromUri(it) }
            }
        }
    }

    private fun initViews() {
        tvHour = findViewById(R.id.tvHour)
        tvDate = findViewById(R.id.tvDate)
        etSearchHome = findViewById(R.id.etSearchHome)
        etSearchTop = findViewById(R.id.etSearchTop)
        rview = findViewById(R.id.rview)
        scrimView = findViewById(R.id.scrim_view)
        searchBarTopContainer = findViewById(R.id.search_bar_top_container)
        ivMic = findViewById(R.id.ivMic)
        ivClearText = findViewById(R.id.ivClearText)

        // --- Inicialización de Vistas de Música ---
        musicContainer = findViewById(R.id.musicContainer)
        tvMusicTitle = findViewById(R.id.tvMusicTitle)
        tvMusicArtist = findViewById(R.id.tvMusicArtist)
        btnToggleMusicSize = findViewById(R.id.btnToggleMusicSize)

        // Controles Grandes
        controlsLayout = findViewById(R.id.controlsLayout)
        btnPrev = findViewById(R.id.btnPrev)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnNext = findViewById(R.id.btnNext)

        // Controles Mini
        miniControlsLayout = findViewById(R.id.miniControlsLayout)
        btnPrevMini = findViewById(R.id.btnPrevMini)
        btnPlayPauseMini = findViewById(R.id.btnPlayPauseMini)
        btnNextMini = findViewById(R.id.btnNextMini)
    }

    private fun setupRecyclerView() {
        appsAdapter = AppsAdapter(emptyList(), this)
        rview.layoutManager = LinearLayoutManager(this)
        rview.adapter = appsAdapter
    }

    private fun setupListeners() {
        etSearchHome.setOnClickListener { toggleSearchView(true) }

        etSearchTop.addTextChangedListener { text ->
            ivClearText.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
            val query = text.toString()
            appsAdapter.filter(query) { filteredList ->
                if (filteredList.size == 1 && query.isNotEmpty()) {
                    launchApp(filteredList.first())
                }
            }
        }
        ivClearText.setOnClickListener { etSearchTop.text.clear() }
        ivMic.setOnClickListener { startSpeechToText() }

        // --- LISTENERS DE MUSICA ---

        // 1. Controles Grandes
        btnPrev.setOnClickListener { sendMusicCommand("prev") }
        btnNext.setOnClickListener { sendMusicCommand("next") }
        btnPlayPause.setOnClickListener { sendMusicCommand("play_pause") }

        // 2. Controles Mini (Hacen lo mismo)
        btnPrevMini.setOnClickListener { sendMusicCommand("prev") }
        btnNextMini.setOnClickListener { sendMusicCommand("next") }
        btnPlayPauseMini.setOnClickListener { sendMusicCommand("play_pause") }

        // 3. Botón de Retraer/Expandir
        btnToggleMusicSize.setOnClickListener {
            isMusicCollapsed = !isMusicCollapsed
            updateMusicUIState()
        }
    }

    // Función que decide qué mostrar según si está retraído o expandido
    private fun updateMusicUIState() {
        if (isMusicCollapsed) {
            // --- MODO RETRAÍDO (COMPACTO) ---
            tvMusicArtist.visibility = View.GONE     // Ocultar Artista
            controlsLayout.visibility = View.GONE    // Ocultar Controles Grandes

            miniControlsLayout.visibility = View.VISIBLE // MOSTRAR Controles Mini

            // Texto combinado y corriendo (Marquee)
            val combinedText = "$currentSongTitle - $currentSongArtist   "
            tvMusicTitle.text = combinedText
            tvMusicTitle.isSelected = true

            // Flecha hacia abajo
            btnToggleMusicSize.setImageResource(android.R.drawable.arrow_down_float)

        } else {
            // --- MODO EXPANDIDO (NORMAL) ---
            tvMusicArtist.visibility = View.VISIBLE  // Mostrar Artista
            controlsLayout.visibility = View.VISIBLE // MOSTRAR Controles Grandes

            miniControlsLayout.visibility = View.GONE // Ocultar Controles Mini

            // Texto normal
            tvMusicTitle.text = currentSongTitle
            tvMusicArtist.text = currentSongArtist
            tvMusicTitle.isSelected = false

            // Flecha hacia arriba
            btnToggleMusicSize.setImageResource(android.R.drawable.arrow_up_float)
        }
    }

    private fun sendMusicCommand(command: String) {
        val intent = Intent("com.example.minimalapp.ACTION_CMD")
        intent.putExtra("command", command)
        sendBroadcast(intent)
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
                        overridePendingTransition(0, 0)
                    }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            rview.updatePadding(bottom = insets.bottom, left = insets.left, right = insets.right)
            searchBarTopContainer.updatePadding(top = insets.top, left = insets.left, right = insets.right)
            tvHour.updatePadding(top = insets.top + 150)
            windowInsets
        }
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
        if (!show) appsAdapter.collapseExpandedItem()
        isSearchViewVisible = show
        val animationDuration = 200L

        if (show) {
            etSearchHome.animate().alpha(0f).setDuration(animationDuration).withEndAction { etSearchHome.visibility = View.GONE }.start()
            tvHour.animate().alpha(0f).setDuration(animationDuration).withEndAction { tvHour.visibility = View.GONE }.start()
            tvDate.animate().alpha(0f).setDuration(animationDuration).withEndAction { tvDate.visibility = View.GONE }.start()
            if (musicContainer.visibility == View.VISIBLE) {
                musicContainer.animate().alpha(0f).setDuration(animationDuration).withEndAction { musicContainer.visibility = View.GONE }.start()
            }
            scrimView.alpha = 0f
            scrimView.visibility = View.VISIBLE
            scrimView.animate().alpha(1f).setDuration(animationDuration).start()
            searchBarTopContainer.alpha = 0f
            searchBarTopContainer.visibility = View.VISIBLE
            searchBarTopContainer.animate().alpha(1f).setDuration(animationDuration).start()
            rview.alpha = 0f
            rview.visibility = View.VISIBLE
            rview.animate().alpha(1f).setDuration(animationDuration).start()
            rview.scrollToPosition(0)
            etSearchTop.requestFocus()
            showKeyboard(etSearchTop)
        } else {
            hideKeyboard(etSearchTop)
            scrimView.animate().alpha(0f).setDuration(animationDuration).withEndAction { scrimView.visibility = View.GONE }.start()
            searchBarTopContainer.animate().alpha(0f).setDuration(animationDuration).withEndAction {
                searchBarTopContainer.visibility = View.GONE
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
        intent?.let { startActivity(it); toggleSearchView(false) }
    }

    private fun openCamera() {
        val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        if (intent.resolveActivity(packageManager) != null) startActivity(intent)
    }

    private fun openPhoneApp() {
        val intent = Intent(Intent.ACTION_DIAL)
        if (intent.resolveActivity(packageManager) != null) startActivity(intent)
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
        isReturningFromAppAction = true
        hideKeyboard(etSearchTop)
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        intent.data = Uri.fromParts("package", app.packageName, null)
        startActivity(intent)
    }

    override fun onUninstallClicked(app: AppInfo) {
        isReturningFromAppAction = true
        hideKeyboard(etSearchTop)
        val intent = Intent(Intent.ACTION_DELETE)
        intent.data = Uri.fromParts("package", app.packageName, null)
        startActivity(intent)
    }

    override fun onAppClicked(app: AppInfo) { launchApp(app) }

    override fun onWallpaperSelected(wallpaperResId: Int) {
        val wallpaperManager = WallpaperManager.getInstance(this)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bitmap = BitmapFactory.decodeResource(resources, wallpaperResId)
                wallpaperManager.setBitmap(bitmap)
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "Fondo actualizado", Toast.LENGTH_SHORT).show() }
            } catch (_: IOException) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "Error", Toast.LENGTH_SHORT).show() }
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
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "Fondo actualizado", Toast.LENGTH_SHORT).show() }
            } catch (_: IOException) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "Error", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun showWallpaperPicker() {
        val wallpaperPicker = WallpaperPickerFragment()
        wallpaperPicker.show(supportFragmentManager, "WallpaperPicker")
    }

    private fun setupSpeechRecognition() {
        requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted: Boolean ->
            if (isGranted) startSpeechToText() else Toast.makeText(this, "Permiso requerido", Toast.LENGTH_SHORT).show()
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(this)
    }

    private fun startSpeechToText() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            speechRecognizer?.startListening(intent)
        } else {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onError(error: Int) {}
    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        if (matches != null && matches.isNotEmpty()) etSearchTop.setText(matches[0])
    }
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    // --- GESTOS ORIGINALES (RESTAURADOS) ---
    private inner class MyGestureListener : GestureDetector.SimpleOnGestureListener() {
        private val swipeThreshold = 100
        private val swipeVelocityThreshold = 100
        override fun onDown(e: MotionEvent): Boolean = true
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (e1 == null) return false
            val diffX = e2.x - e1.x
            val diffY = e2.y - e1.y
            if (abs(diffX) > abs(diffY)) {
                if (abs(diffX) > swipeThreshold && abs(velocityX) > swipeVelocityThreshold) {
                    if (diffX > 0) onSwipeRight() else onSwipeLeft()
                    return true
                }
            } else {
                if (abs(diffY) > swipeThreshold && abs(velocityY) > swipeVelocityThreshold) {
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

        private fun onSwipeDown() {
            if (!isSearchViewVisible) toggleSearchView(true)
        }

        private fun onSwipeLeft() {
            openCamera()
        }

        private fun onSwipeRight() {
            openPhoneApp()
        }
    }
}