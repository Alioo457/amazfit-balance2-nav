package id.amazfit.navcompanion

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.MapTileProviderArray
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), LocationListener, SensorEventListener, TextToSpeech.OnInitListener {

    companion object {
        private const val GTR1_CHANNEL_ID = "amazfit_gtr1_turn_channel"
        private const val GTR1_NOTIF_ID = 2002
    }

    private lateinit var mapView: MapView
    private lateinit var etSearch: EditText
    private lateinit var btnClearSearch: TextView
    private lateinit var lvSuggestions: ListView
    private lateinit var searchCard: View
    private lateinit var quickPlacesBar: View
    private lateinit var btnQuickHome: TextView
    private lateinit var btnQuickWork: TextView
    private lateinit var btnQuickFavs: TextView
    private lateinit var btnImportGpx: TextView
    private lateinit var btnQuickPoi: TextView
    private lateinit var btnRecordTrip: TextView
    private lateinit var btnTripHistory: TextView
    private var autoRecordedThisNav: Boolean = false
    private var hasShownArrivalReport: Boolean = false
    private lateinit var navTopBanner: View
    private lateinit var tvNavArrow: TextView
    private lateinit var tvNavDistance: TextView
    private lateinit var tvNavInstruction: TextView
    private lateinit var tvPhoneSpeedLimit: TextView
    private lateinit var btnVoiceToggle: TextView
    private lateinit var btnMapTheme: TextView
    private lateinit var btnCompassLock: TextView
    private lateinit var btnTilt3D: TextView
    private lateinit var view3DHorizonScrim: View
    @Volatile private var is3DPerspectiveEnabled: Boolean = true
    private var isPhoneTilted3D: Boolean = false
    private lateinit var btnSettings: TextView
    private lateinit var idleBottomBar: View
    private lateinit var tvIdleStatus: TextView
    private lateinit var routePreviewSheet: View
    private lateinit var tvPreviewTitle: TextView
    private lateinit var btnSavePlace: TextView
    private lateinit var btnDownloadRouteOffline: Button
    private lateinit var tvPreviewSummary: TextView
    private lateinit var tvPreviewNote: TextView
    private lateinit var tvPreviewWeather: TextView
    private lateinit var btnAddStop: TextView
    private lateinit var btnExportGpx: TextView
    private lateinit var cbAvoidTolls: CheckBox
    private lateinit var altRoutesContainer: LinearLayout
    private lateinit var chipCar: TextView
    private lateinit var chipMotor: TextView
    private lateinit var chipBike: TextView
    private lateinit var chipWalk: TextView
    private lateinit var chipHike: TextView
    private lateinit var chipBus: TextView
    private lateinit var activeNavBottomBar: View
    private lateinit var tvActiveEta: TextView
    private lateinit var tvActiveMeta: TextView
    private lateinit var btnHeadingBack: Button

    private lateinit var locationManager: LocationManager
    private var sensorManager: SensorManager? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    @Volatile private var voiceEnabled = true
    private var lastSpokenKey = ""
    private var lastGtr1Key = ""
    @Volatile private var lastOverspeedSpeakMs: Long = 0L
    @Volatile private var lastGtr1OverspeedMs: Long = 0L

    @Volatile private var currentLocation: GeoPoint = GeoPoint(-6.200000, 106.816666)
    @Volatile private var hasLocationFix: Boolean = false
    @Volatile private var hasValidBearing: Boolean = false
    @Volatile private var currentHeading: Double = 0.0
    @Volatile private var hasCompassHeading: Boolean = false
    @Volatile private var compassHeadingDeg: Double = 0.0
    @Volatile private var northUpLocked: Boolean = false
    @Volatile private var lastCompassPushMs: Long = 0L
    private val rotMatrix = FloatArray(9)
    private val orientAngles = FloatArray(3)
    private var gravityVals: FloatArray? = null
    private var geomagVals: FloatArray? = null

    @Volatile private var currentSpeedKmh: Int = 0
    @Volatile private var currentSpeedMs: Float = 0f

    @Volatile private var selectedMode: VehicleMode = VehicleMode.MOTORCYCLE
    @Volatile private var avoidTolls: Boolean = true
    @Volatile private var darkMapMode: Boolean = true
    @Volatile private var watchZoom: Int = 16
    @Volatile private var phoneZoomId = 0L
    private val watchPrefs by lazy { getSharedPreferences("zepp_navigation", MODE_PRIVATE) }
    private val watchAlerts = WatchAlerts()

    private fun adjustWatchZoom(delta: Int) {
        val next = (watchZoom + delta).coerceIn(14, 18)
        if (next == watchZoom) return
        phoneZoomId = maxOf(System.currentTimeMillis(), phoneZoomId + 1)
        watchZoom = next
        pushPayload(active = isNavigating, forceMapRender = true)
    }

    // Preview vs Active Navigation state
    @Volatile private var previewDest: GeoPoint? = null
    @Volatile private var previewLabel: String = ""
    @Volatile private var previewRoutes: List<RouteResult> = emptyList()
    @Volatile private var selectedRouteIdx: Int = 0

    @Volatile private var isNavigating: Boolean = false
    @Volatile private var activeRoute: RouteResult? = null
    @Volatile private var activeDestination: GeoPoint? = null
    @Volatile private var activeDestLabel: String = ""
    @Volatile private var currentStepIndex: Int = 0
    @Volatile private var lastRerouteMs: Long = 0L

    // v4.0 Hiking/Trail & Auto Heading Back state
    @Volatile private var maxRouteProgressMeters: Double = 0.0
    @Volatile private var reverseMotionStreak: Int = 0
    @Volatile private var lastClosestRouteIdx: Int = 0
    @Volatile private var isHeadingBackMode: Boolean = false
    @Volatile private var lastTurnStepIdx: Int = -1
    @Volatile private var currentStepInitialDist: Double = 200.0
    @Volatile private var lastWakeAlertMs: Long = 0L
    @Volatile private var lastOffRouteSpeakMs: Long = 0L
    private val viaPoints = mutableListOf<GeoPoint>()
    private val viaLabels = mutableListOf<String>()
    @Volatile private var pendingGpxExportXml: String? = null

    private val gpxPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            promptGpxImportMode(uri)
        }
    }

    private val gpxExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri: Uri? ->
        val xml = pendingGpxExportXml
        pendingGpxExportXml = null
        if (uri != null && !xml.isNullOrBlank()) {
            thread {
                val ok = try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(xml.toByteArray(Charsets.UTF_8))
                    }
                    true
                } catch (_: Exception) {
                    false
                }
                runOnUiThread {
                    Toast.makeText(
                        this,
                        if (ok) localized("File .gpx berhasil disimpan!", "已保存 GPX 文件") else localized("Gagal menyimpan file .gpx", "无法保存 GPX 文件"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private val routeLines = mutableListOf<Polyline>()
    private val waypointMarkers = mutableListOf<Marker>()
    private var userMarker: Marker? = null
    private var destMarker: Marker? = null

    private val suggestions = mutableListOf<PlaceSuggestion>()
    private lateinit var suggestionAdapter: SuggestionAdapter
    private var searchRequestSeq = 0
    private var pendingSearchRunnable: Runnable? = null

    private var phoneVisible = false
    private var mapNeedsCenter = false
    private var pendingNavUi: (() -> Unit)? = null
    private var lastFix: Location? = null
    private val powerManager by lazy { getSystemService(android.os.PowerManager::class.java) }
    private val uiHandler = Handler(Looper.getMainLooper())
    private val watchMaps = WatchMapPipeline(uiHandler, ::watchMapInterval, {
        phoneVisible || NavLocalServer.isWatchConnected() || SavedPlacesManager.isHuaweiEnabled(this)
    }) { png, frame ->
        if (NavLocalServer.updateMapPng(png, frame.zoom, frame.north, frame.heading) && SavedPlacesManager.isHuaweiEnabled(this)) {
            thread(isDaemon = true, name = "HuaweiMapSend") {
                HuaweiWearBridge.sendMapPng(this, png)
            }
        }
    }
    private val statusTicker = object : Runnable {
        override fun run() {
            refreshStatusLabels()
            uiHandler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val osmBase = File(filesDir, "osmdroid").apply { mkdirs() }
        val osmTiles = File(cacheDir, "osmdroid_tiles").apply { mkdirs() }
        Configuration.getInstance().apply {
            osmdroidBasePath = osmBase
            osmdroidTileCache = osmTiles
            userAgentValue = "$packageName/3.0.1"
        }
        NavMapRenderer.init(this)
        createGtr1NotificationChannel()

        northUpLocked = SavedPlacesManager.isNorthUpLocked(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager

        val handleWatchZoom: (Int) -> Unit = { newZoom ->
            if (newZoom != watchZoom) {
                watchZoom = newZoom
                pushPayload(active = isNavigating, forceMapRender = true)
            }
        }
        val handleWatchToggleCompass: (Boolean?) -> Unit = { forcedState ->
            runOnUiThread {
                val next = forcedState ?: !northUpLocked
                if (next != northUpLocked) {
                    setNorthUpLockedState(next, showToast = false)
                }
            }
        }
        NavLocalServer.onZoomRequested = { zoom, seenId ->
            runOnUiThread {
                if (phoneZoomId == 0L || seenId == phoneZoomId) handleWatchZoom(zoom)
                // Zepp sends its zoom with every poll, including the first after reconnect.
                watchMaps.resumeIfNeeded()
            }
        }
        NavLocalServer.onCompassLockRequested = handleWatchToggleCompass
        NavLocalServer.start()

        HuaweiWearBridge.onZoomRequested = handleWatchZoom
        HuaweiWearBridge.onToggleCompassRequested = { handleWatchToggleCompass(null) }
        if (SavedPlacesManager.isHuaweiEnabled(this)) {
            HuaweiWearBridge.connectAndAuthorize(this)
        }

        setContentView(R.layout.activity_main)

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val topOverlay = findViewById<View>(R.id.topOverlay)
        val bottomOverlay = findViewById<View>(R.id.bottomOverlay)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootLayout)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            topOverlay.setPadding(dp(12), bars.top + dp(8), dp(12), 0)
            bottomOverlay.setPadding(0, 0, 0, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        bindViews()
        setupMap()
        setupSearch()
        setupQuickPlaces()
        setupVehicleControls()
        setupActionButtons()
        updateCompassLockUI()

        tts = TextToSpeech(this, this)

        requestPermissionsAndStart()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun bindViews() {
        mapView = findViewById(R.id.mapView)
        etSearch = findViewById(R.id.etSearch)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        lvSuggestions = findViewById(R.id.lvSuggestions)
        searchCard = findViewById(R.id.searchCard)
        quickPlacesBar = findViewById(R.id.quickPlacesBar)
        btnQuickHome = findViewById(R.id.btnQuickHome)
        btnQuickWork = findViewById(R.id.btnQuickWork)
        btnQuickFavs = findViewById(R.id.btnQuickFavs)
        btnImportGpx = findViewById(R.id.btnImportGpx)
        btnQuickPoi = findViewById(R.id.btnQuickPoi)
        btnRecordTrip = findViewById(R.id.btnRecordTrip)
        btnTripHistory = findViewById(R.id.btnTripHistory)
        navTopBanner = findViewById(R.id.navTopBanner)
        tvNavArrow = findViewById(R.id.tvNavArrow)
        tvNavDistance = findViewById(R.id.tvNavDistance)
        tvNavInstruction = findViewById(R.id.tvNavInstruction)
        tvPhoneSpeedLimit = findViewById(R.id.tvPhoneSpeedLimit)
        btnVoiceToggle = findViewById(R.id.btnVoiceToggle)
        btnMapTheme = findViewById(R.id.btnMapTheme)
        btnCompassLock = findViewById(R.id.btnCompassLock)
        btnTilt3D = findViewById(R.id.btnTilt3D)
        view3DHorizonScrim = findViewById(R.id.view3DHorizonScrim)
        btnSettings = findViewById(R.id.btnSettings)
        findViewById<TextView>(R.id.watchZoomIn).setOnClickListener { adjustWatchZoom(1) }
        findViewById<TextView>(R.id.watchZoomOut).setOnClickListener { adjustWatchZoom(-1) }
        idleBottomBar = findViewById(R.id.idleBottomBar)
        tvIdleStatus = findViewById(R.id.tvIdleStatus)
        routePreviewSheet = findViewById(R.id.routePreviewSheet)
        tvPreviewTitle = findViewById(R.id.tvPreviewTitle)
        btnSavePlace = findViewById(R.id.btnSavePlace)
        btnDownloadRouteOffline = findViewById(R.id.btnDownloadRouteOffline)
        tvPreviewSummary = findViewById(R.id.tvPreviewSummary)
        tvPreviewNote = findViewById(R.id.tvPreviewNote)
        tvPreviewWeather = findViewById(R.id.tvPreviewWeather)
        btnAddStop = findViewById(R.id.btnAddStop)
        btnExportGpx = findViewById(R.id.btnExportGpx)
        cbAvoidTolls = findViewById(R.id.cbAvoidTolls)
        altRoutesContainer = findViewById(R.id.altRoutesContainer)
        chipCar = findViewById(R.id.chipCar)
        chipMotor = findViewById(R.id.chipMotor)
        chipBike = findViewById(R.id.chipBike)
        chipWalk = findViewById(R.id.chipWalk)
        chipHike = findViewById(R.id.chipHike)
        chipBus = findViewById(R.id.chipBus)
        activeNavBottomBar = findViewById(R.id.activeNavBottomBar)
        tvActiveEta = findViewById(R.id.tvActiveEta)
        tvActiveMeta = findViewById(R.id.tvActiveMeta)
        btnHeadingBack = findViewById(R.id.btnHeadingBack)
    }

    private fun setupMap() {
        // Direct in-process tile provider backed by NavMapRenderer's shared disk cache
        // (filesDir/offline_tiles) + 4-mirror HTTPS fallback. No 127.0.0.1 HTTP loopback or SqlTileWriter!
        val sharedTileSource = XYTileSource(
            "AmazfitSharedOSM",
            0,
            19,
            256,
            ".png",
            arrayOf("https://tile.openstreetmap.org/")
        )
        val directProvider = MapTileProviderArray(
            sharedTileSource,
            SimpleRegisterReceiver(this),
            arrayOf(SharedTileModuleProvider())
        )
        mapView.setTileProvider(directProvider)
        mapView.setUseDataConnection(true)
        mapView.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        applyMapTheme()
        mapView.setMultiTouchControls(true)
        mapView.controller.setZoom(16.0)
        mapView.controller.setCenter(currentLocation)

        userMarker = Marker(mapView).apply {
            position = currentLocation
            title = localized("Posisi Anda", "我的位置")
            icon = createUserDotDrawable()
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        }
        mapView.overlays.add(userMarker)

        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                lvSuggestions.visibility = View.GONE
                hideKeyboard()
                return false
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (p != null && !isNavigating) {
                    lvSuggestions.visibility = View.GONE
                    hideKeyboard()
                    openRoutePreview(p, localized("Titik di Peta (%.4f, %.4f)", "地图选点 (%.4f, %.4f)").format(p.latitude, p.longitude))
                }
                return true
            }
        })
        mapView.overlays.add(eventsOverlay)
    }

    private fun createUserDotDrawable(): BitmapDrawable {
        val sz = dp(28)
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = sz / 2f
        c.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4400E5FF")
        })
        c.drawCircle(r, r, r * 0.56f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        })
        c.drawCircle(r, r, r * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00E676")
        })
        return BitmapDrawable(resources, bmp)
    }

    private fun applyMapTheme() {
        val overlay = mapView.overlayManager.tilesOverlay
        if (darkMapMode) {
            overlay.setColorFilter(NavMapRenderer.createDarkMapColorFilter())
            // Loading tiles also pass through the invert filter, so pre-invert tones render deep AMOLED dark
            overlay.loadingBackgroundColor = Color.parseColor("#EFECE8")
            overlay.loadingLineColor = Color.parseColor("#DCD7D0")
        } else {
            overlay.setColorFilter(null)
            overlay.loadingBackgroundColor = Color.parseColor("#E8ECEF")
            overlay.loadingLineColor = Color.parseColor("#CFD8DC")
        }
        btnMapTheme.text = if (darkMapMode) "🌙" else "☀️"
        mapView.invalidate()
    }

    private fun setupSearch() {
        suggestionAdapter = SuggestionAdapter()
        lvSuggestions.adapter = suggestionAdapter

        lvSuggestions.setOnItemClickListener { _, _, position, _ ->
            val item = suggestions.getOrNull(position) ?: return@setOnItemClickListener
            lvSuggestions.visibility = View.GONE
            hideKeyboard()
            etSearch.setText(item.name)
            saveRecentPlace(item)
            openRoutePreview(item.location, item.name)
        }

        etSearch.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && etSearch.text.isNullOrBlank()) {
                showRecentSearches()
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim().orEmpty()
                btnClearSearch.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                pendingSearchRunnable?.let { uiHandler.removeCallbacks(it) }
                if (q.length < 2) {
                    if (etSearch.hasFocus() && q.isEmpty()) showRecentSearches()
                    else lvSuggestions.visibility = View.GONE
                    return
                }
                val r = Runnable { fetchAutocomplete(q) }
                pendingSearchRunnable = r
                uiHandler.postDelayed(r, 350L)
            }
        })

        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                executeDirectSearch()
                true
            } else false
        }

        btnClearSearch.setOnClickListener {
            etSearch.setText("")
            lvSuggestions.visibility = View.GONE
        }

        findViewById<View>(R.id.btnSearchAction).setOnClickListener {
            executeDirectSearch()
        }
    }

    private fun setupVehicleControls() {
        val chips = mapOf(
            VehicleMode.CAR to chipCar,
            VehicleMode.MOTORCYCLE to chipMotor,
            VehicleMode.BIKE to chipBike,
            VehicleMode.WALK to chipWalk,
            VehicleMode.HIKE to chipHike,
            VehicleMode.BUS to chipBus
        )
        for ((mode, view) in chips) {
            view.setOnClickListener {
                if (selectedMode != mode) {
                    selectedMode = mode
                    if (mode == VehicleMode.MOTORCYCLE) {
                        avoidTolls = true
                        cbAvoidTolls.isChecked = true
                    }
                    updateVehicleChipUI()
                    recalculatePreviewRoute()
                }
            }
        }
        cbAvoidTolls.isChecked = avoidTolls
        cbAvoidTolls.setOnCheckedChangeListener { _, isChecked ->
            avoidTolls = isChecked
            recalculatePreviewRoute()
        }
        updateVehicleChipUI()
    }

    private fun updateVehicleChipUI() {
        val pairs = listOf(
            VehicleMode.CAR to chipCar,
            VehicleMode.MOTORCYCLE to chipMotor,
            VehicleMode.BIKE to chipBike,
            VehicleMode.WALK to chipWalk,
            VehicleMode.HIKE to chipHike,
            VehicleMode.BUS to chipBus
        )
        for ((mode, chip) in pairs) {
            val active = mode == selectedMode
            chip.setBackgroundResource(if (active) R.drawable.bg_chip_active else R.drawable.bg_chip_idle)
            chip.setTextColor(if (active) Color.parseColor("#0B0F14") else Color.parseColor("#D9E2EC"))
        }
        cbAvoidTolls.visibility = when (selectedMode) {
            VehicleMode.CAR, VehicleMode.BUS -> View.VISIBLE
            else -> View.GONE
        }
    }

    private fun setupQuickPlaces() {
        refreshQuickPlacesUI()

        btnQuickHome.setOnClickListener {
            val home = SavedPlacesManager.getHome(this)
            if (home != null) {
                openRoutePreview(home.toGeoPoint(), home.name)
            } else {
                promptSetHomeOrWork(isHome = true)
            }
        }
        btnQuickHome.setOnLongClickListener {
            promptEditHomeOrWork(isHome = true)
            true
        }

        btnQuickWork.setOnClickListener {
            val work = SavedPlacesManager.getWork(this)
            if (work != null) {
                openRoutePreview(work.toGeoPoint(), work.name)
            } else {
                promptSetHomeOrWork(isHome = false)
            }
        }
        btnQuickWork.setOnLongClickListener {
            promptEditHomeOrWork(isHome = false)
            true
        }

        btnQuickFavs.setOnClickListener {
            showFavoritesDialog()
        }

        btnImportGpx.setOnClickListener {
            try {
                gpxPickerLauncher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*"))
            } catch (_: Exception) {
                Toast.makeText(this, localized("Tidak dapat membuka pemilih file GPX", "无法打开 GPX 文件选择器"), Toast.LENGTH_SHORT).show()
            }
        }

        btnQuickPoi.setOnClickListener {
            showPoiCategoryDialog(addAsViaStop = false)
        }

        btnRecordTrip.setOnClickListener {
            toggleTripRecording()
        }

        btnTripHistory.setOnClickListener {
            showTripHistoryDialog()
        }

        btnAddStop.setOnClickListener {
            showMultiStopDialog()
        }

        btnExportGpx.setOnClickListener {
            val route = previewRoutes.getOrNull(selectedRouteIdx)
            if (route == null || route.geometry.size < 2) {
                Toast.makeText(this, localized("Tunggu rute selesai dihitung", "请等待路线计算完成"), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val title = previewLabel.ifBlank { localized("Rute Touring", "出行路线") }
            pendingGpxExportXml = GpxAndElevationManager.exportRouteToGpx(route, title)
            val safeFile = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifBlank { "route" } + ".gpx"
            try {
                gpxExportLauncher.launch(safeFile)
            } catch (_: Exception) {
                Toast.makeText(this, localized("Tidak dapat membuka dialog simpan GPX", "无法打开 GPX 保存窗口"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun promptGpxImportMode(uri: Uri) {
        val modes = arrayOf(
            localized("⛰️ Hiking / Trail (3.5 km/j + Elevasi)", "⛰️ 徒步越野（3.5 km/h，含海拔）"),
            localized("🏍️ Touring Motor (Bebas Tol + Speed Sign)", "🏍️ 摩托车（避开收费路段，显示限速）"),
            localized("🚴 Bersepeda / Gowes (20 km/j + ClimbPro)", "🚴 骑行（20 km/h，ClimbPro）")
        )
        AlertDialog.Builder(this)
            .setTitle(localized("Pilih Mode untuk File GPX", "选择 GPX 出行方式"))
            .setItems(modes) { _, which ->
                val targetMode = when (which) {
                    1 -> VehicleMode.MOTORCYCLE
                    2 -> VehicleMode.BIKE
                    else -> VehicleMode.HIKE
                }
                importGpxUri(uri, targetMode)
            }
            .setNegativeButton(localized("Batal", "取消"), null)
            .show()
    }

    private fun importGpxUri(uri: Uri, targetMode: VehicleMode) {
        val displayName = resolveDisplayName(uri) ?: localized("Jalur GPX", "GPX 轨迹")
        Toast.makeText(this, localized("Membaca GPX (${targetMode.shortLabel}): $displayName...", "正在读取 GPX（${targetMode.shortLabel}）$displayName…"), Toast.LENGTH_SHORT).show()
        thread {
            val parsed = try {
                contentResolver.openInputStream(uri)?.use { input ->
                    GpxAndElevationManager.parseGpx(input, displayName, targetMode)
                }
            } catch (_: Exception) {
                null
            }
            val enriched = if (parsed != null) {
                GpxAndElevationManager.enrichRouteWithElevation(parsed)
            } else null

            runOnUiThread {
                if (enriched == null || enriched.geometry.size < 2) {
                    Toast.makeText(this, localized("File GPX tidak valid atau kosong", "GPX 文件无效或为空"), Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                viaPoints.clear()
                viaLabels.clear()
                updateAddStopButtonUI()
                selectedMode = targetMode
                updateVehicleChipUI()
                previewDest = enriched.geometry.last()
                previewLabel = enriched.summaryLabel.removePrefix("GPX: ").ifBlank { displayName }
                val prefix = when (targetMode) {
                    VehicleMode.MOTORCYCLE -> "🏍️ "
                    VehicleMode.BIKE -> "🚴 "
                    else -> "⛰️ "
                }
                tvPreviewTitle.text = "$prefix$previewLabel"
                updateSaveStarUI()
                previewRoutes = listOf(enriched)
                selectedRouteIdx = 0
                idleBottomBar.visibility = View.GONE
                routePreviewSheet.visibility = View.VISIBLE
                renderPreviewRoutesOnMap()
                updatePreviewSummaryUI()
                fetchAndShowDestinationWeather(enriched.geometry.last())
                val wpInfo = if (enriched.waypoints.isNotEmpty()) localized(" • ${enriched.waypoints.size} waypoint", " • ${enriched.waypoints.size} 个途经点") else ""
                Toast.makeText(this, localized("GPX dimuat$wpInfo! Tekan ▶ Mulai", "已加载 GPX$wpInfo，请点击 ▶ 开始"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showPoiCategoryDialog(addAsViaStop: Boolean) {
        val categories = PoiCategory.values()
        val labels = categories.map { "${it.icon} ${it.label}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(if (addAsViaStop) localized("➕ Tambah Titik Singgah dari POI", "➕ 从附近地点添加途经点") else localized("⛽ Cari POI Terdekat (3.5 km)", "⛽ 搜索附近地点（3.5 公里）"))
            .setItems(labels) { _, which ->
                val cat = categories[which]
                val searchCenter = if (addAsViaStop && previewDest != null) {
                    GeoPoint(
                        (currentLocation.latitude + previewDest!!.latitude) / 2.0,
                        (currentLocation.longitude + previewDest!!.longitude) / 2.0
                    )
                } else {
                    currentLocation
                }
                Toast.makeText(this, localized("Mencari ${cat.label} terdekat...", "正在搜索附近的${cat.label}…"), Toast.LENGTH_SHORT).show()
                thread {
                    val pois = TouringServicesManager.searchNearbyPois(searchCenter, cat)
                    runOnUiThread {
                        if (pois.isEmpty()) {
                            Toast.makeText(this, localized("${cat.label} tidak ditemukan di radius 3.5 km", "3.5 公里内未找到${cat.label}"), Toast.LENGTH_SHORT).show()
                            return@runOnUiThread
                        }
                        val poiLabels = pois.map { "${it.category.icon} ${it.name} (${formatDistance(it.distanceMeters)})" }.toTypedArray()
                        AlertDialog.Builder(this)
                            .setTitle(localized("${cat.icon} ${cat.label} Terdekat", "${cat.icon} 附近的${cat.label}"))
                            .setItems(poiLabels) { _, idx ->
                                val picked = pois[idx]
                                if (addAsViaStop && previewDest != null) {
                                    viaPoints.add(picked.location)
                                    viaLabels.add(picked.name)
                                    updateAddStopButtonUI()
                                    recalculatePreviewRoute()
                                    Toast.makeText(this, localized("Ditambahkan singgah: ${picked.name}", "已添加途经点 ${picked.name}"), Toast.LENGTH_SHORT).show()
                                } else {
                                    openRoutePreview(picked.location, picked.name)
                                }
                            }
                            .setNegativeButton(localized("Tutup", "关闭"), null)
                            .show()
                    }
                }
            }
            .setNegativeButton(localized("Batal", "取消"), null)
            .show()
    }

    private fun showMultiStopDialog() {
        val opts = mutableListOf(
            localized("⛽ Tambah dari POI (SPBU / Masjid / Rest Area)", "⛽ 从附近地点添加（加油站、清真寺、休息区）"),
            localized("📍 Tambah dari Favorit / Rumah / Kantor", "📍 从收藏、家或公司添加")
        )
        if (viaPoints.isNotEmpty()) {
            opts.add(localized("🗑️ Hapus Semua Titik Singgah (${viaPoints.size})", "🗑️ 清空途经点（${viaPoints.size}）"))
        }
        val title = if (viaLabels.isEmpty()) localized("➕ Multi-Stop Touring Planner", "➕ 多途经点路线规划") else localized("Singgah: ", "途经点：") + "${viaLabels.joinToString(" → ")}"
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(opts.toTypedArray()) { _, which ->
                when (which) {
                    0 -> showPoiCategoryDialog(addAsViaStop = true)
                    1 -> {
                        val saved = mutableListOf<SavedPlace>()
                        SavedPlacesManager.getHome(this)?.let { saved.add(it) }
                        SavedPlacesManager.getWork(this)?.let { saved.add(it) }
                        saved.addAll(SavedPlacesManager.getFavorites(this))
                        if (saved.isEmpty()) {
                            Toast.makeText(this, localized("Belum ada lokasi tersimpan", "暂无保存的地点"), Toast.LENGTH_SHORT).show()
                        } else {
                            val names = saved.map { it.name }.toTypedArray()
                            AlertDialog.Builder(this)
                                .setTitle(localized("Pilih Lokasi Singgah", "选择途经点"))
                                .setItems(names) { _, idx ->
                                    val sp = saved[idx]
                                    viaPoints.add(sp.toGeoPoint())
                                    viaLabels.add(sp.name)
                                    updateAddStopButtonUI()
                                    recalculatePreviewRoute()
                                }
                                .setNegativeButton(localized("Batal", "取消"), null)
                                .show()
                        }
                    }
                    2 -> {
                        viaPoints.clear()
                        viaLabels.clear()
                        updateAddStopButtonUI()
                        recalculatePreviewRoute()
                    }
                }
            }
            .setNegativeButton(localized("Tutup", "关闭"), null)
            .show()
    }

    private fun updateAddStopButtonUI() {
        if (::btnAddStop.isInitialized) {
            btnAddStop.text = localized("➕ Singgah (${viaPoints.size})", "➕ 途经点 (${viaPoints.size})")
        }
    }

    private fun toggleTripRecording() {
        if (!TripRecorder.isRecording) {
            autoRecordedThisNav = false
            TripRecorder.start()
            btnRecordTrip.text = localized("⏹️ Stop", "⏹️ 停止")
            btnRecordTrip.setTextColor(Color.parseColor("#00FF88"))
            Toast.makeText(this, localized("⏺️ Merekam jejak perjalanan (Laporan 3D & GPX aktif)!", "⏺️ 正在记录轨迹，可生成 3D 报告和 GPX"), Toast.LENGTH_SHORT).show()
        } else {
            val defaultTitle = activeDestLabel.ifBlank {
                localized("Rekaman ", "行程 ") + "${SimpleDateFormat(localized("dd MMM HH:mm", "MM月dd日 HH:mm"), if (simplifiedChinese) Locale.CHINA else Locale("id", "ID")).format(Date())}"
            }
            val modeLbl = activeRoute?.mode?.shortLabel ?: selectedMode.shortLabel
            val record = TripRecorder.buildTripRecord(defaultTitle, modeLbl)
            val summary = TripRecorder.stop()
            autoRecordedThisNav = false
            btnRecordTrip.text = localized("⏺️ Rekam", "⏺️ 记录")
            btnRecordTrip.setTextColor(Color.parseColor("#FF5252"))
            if (record != null && summary.pointCount >= 2) {
                TripHistoryManager.saveTrip(this, record)
                openTripReport(record.id, isDemo = false)
            } else {
                Toast.makeText(
                    this,
                    localized("Rekaman terlalu singkat (${summary.pointCount} titik GPS). Bergerak minimal >15 m untuk Laporan 3D.", "轨迹过短（${summary.pointCount} 个定位点），移动超过 15 米才能生成 3D 报告。"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showTripHistoryDialog() {
        val trips = TripHistoryManager.loadTrips(this)
        val items = mutableListOf<String>()
        val dateFmt = SimpleDateFormat(localized("dd MMM HH:mm", "MM月dd日 HH:mm"), if (simplifiedChinese) Locale.CHINA else Locale("id", "ID"))
        for (t in trips) {
            items.add("🏔️ ${t.title}\n    ${t.modeLabel} • ${formatDistance(t.distanceMeters)} • +${t.climbMeters} m • ${dateFmt.format(Date(t.endTimeMs))}")
        }
        items.add(localized("✨ Preview Demo 3D (Touring Puncak Bromo 18.4 km)", "✨ 预览 3D 示例（布罗莫火山 18.4 公里）"))

        AlertDialog.Builder(this)
            .setTitle(localized("📊 Riwayat & Laporan 3D (${trips.size})", "📊 历史行程与 3D 报告（${trips.size}）"))
            .setItems(items.toTypedArray()) { _, which ->
                if (which < trips.size) {
                    openTripReport(trips[which].id, isDemo = false)
                } else {
                    openTripReport(null, isDemo = true)
                }
            }
            .setNegativeButton(localized("Tutup", "关闭"), null)
            .show()
    }

    private fun openTripReport(tripId: String?, isDemo: Boolean) {
        val i = Intent(this, TripReportActivity::class.java).apply {
            if (!tripId.isNullOrBlank()) putExtra(TripReportActivity.EXTRA_TRIP_ID, tripId)
            putExtra(TripReportActivity.EXTRA_DEMO_MODE, isDemo)
        }
        startActivity(i)
    }

    private fun finalizeTripAndOpenReportIfEligible(minDistMeters: Double, minPoints: Int) {
        if (!TripRecorder.isRecording) return
        val summary = TripRecorder.getSummary()
        val destTitle = activeDestLabel.ifBlank { localized("Perjalanan Amazfit Nav", "Amazfit 导航行程") }
        val modeLbl = activeRoute?.mode?.shortLabel ?: selectedMode.shortLabel
        val record = if (summary.pointCount >= minPoints && summary.distanceMeters >= minDistMeters) {
            TripRecorder.buildTripRecord(destTitle, modeLbl)
        } else {
            null
        }
        TripRecorder.stop()
        autoRecordedThisNav = false
        runOnUiThread {
            btnRecordTrip.text = localized("⏺️ Rekam", "⏺️ 记录")
            btnRecordTrip.setTextColor(Color.parseColor("#FF5252"))
            if (record != null) {
                TripHistoryManager.saveTrip(this, record)
                openTripReport(record.id, isDemo = false)
            }
        }
    }

    private fun fetchAndShowDestinationWeather(dest: GeoPoint) {
        tvPreviewWeather.visibility = View.GONE
        thread {
            val summary = TouringServicesManager.fetchWeatherSummary(dest.latitude, dest.longitude)
            runOnUiThread {
                if (previewDest != dest || summary.isNullOrBlank()) return@runOnUiThread
                tvPreviewWeather.text = summary
                tvPreviewWeather.visibility = View.VISIBLE
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun refreshQuickPlacesUI() {
        val home = SavedPlacesManager.getHome(this)
        val work = SavedPlacesManager.getWork(this)
        val favCount = SavedPlacesManager.getFavorites(this).size
        btnQuickHome.text = if (home != null) localized("🏠 Rumah ✓", "🏠 家 ✓") else localized("🏠 Rumah", "🏠 家")
        btnQuickWork.text = if (work != null) localized("🏢 Kantor ✓", "🏢 公司 ✓") else localized("🏢 Kantor", "🏢 公司")
        btnQuickFavs.text = if (favCount > 0) localized("⭐ Favorit ($favCount)", "⭐ 收藏 ($favCount)") else localized("⭐ Favorit", "⭐ 收藏")
    }

    private fun promptSetHomeOrWork(isHome: Boolean) {
        val title = if (isHome) localized("Rumah", "家") else localized("Kantor", "公司")
        AlertDialog.Builder(this)
            .setTitle(localized("Lokasi $title Belum Disimpan", "尚未设置“$title”"))
            .setMessage(localized("Anda dapat menyimpan posisi GPS saat ini sebagai $title, atau cari alamat di kolom pencarian lalu tekan tombol ☆.", "可将当前位置设为“$title”，也可搜索地址后点击 ☆。"))
            .setPositiveButton(localized("Simpan Posisi Saat Ini", "保存当前位置")) { _, _ ->
                val place = SavedPlace(
                    name = title,
                    subtitle = "%.5f, %.5f".format(currentLocation.latitude, currentLocation.longitude),
                    lat = currentLocation.latitude,
                    lon = currentLocation.longitude
                )
                if (isHome) SavedPlacesManager.setHome(this, place) else SavedPlacesManager.setWork(this, place)
                refreshQuickPlacesUI()
                Toast.makeText(this, localized("Lokasi $title berhasil disimpan", "已保存“$title”"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(localized("Batal", "取消"), null)
            .show()
    }

    private fun promptEditHomeOrWork(isHome: Boolean) {
        val title = if (isHome) localized("Rumah", "家") else localized("Kantor", "公司")
        val current = if (isHome) SavedPlacesManager.getHome(this) else SavedPlacesManager.getWork(this)
        val options = mutableListOf(localized("Simpan Posisi GPS Saat Ini sebagai $title", "将当前位置设为“$title”"))
        if (current != null) options.add(localized("Hapus Lokasi $title", "删除“$title”"))
        AlertDialog.Builder(this)
            .setTitle(localized("Kelola Lokasi $title", "管理“$title”"))
            .setItems(options.toTypedArray()) { _, which ->
                if (which == 0) {
                    val place = SavedPlace(
                        name = title,
                        subtitle = "%.5f, %.5f".format(currentLocation.latitude, currentLocation.longitude),
                        lat = currentLocation.latitude,
                        lon = currentLocation.longitude
                    )
                    if (isHome) SavedPlacesManager.setHome(this, place) else SavedPlacesManager.setWork(this, place)
                    refreshQuickPlacesUI()
                    Toast.makeText(this, localized("Lokasi $title diperbarui", "已更新“$title”"), Toast.LENGTH_SHORT).show()
                } else {
                    if (isHome) SavedPlacesManager.setHome(this, null) else SavedPlacesManager.setWork(this, null)
                    refreshQuickPlacesUI()
                    Toast.makeText(this, localized("Lokasi $title dihapus", "已删除“$title”"), Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun showFavoritesDialog() {
        val favs = SavedPlacesManager.getFavorites(this)
        if (favs.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(localized("⭐ Tempat Favorit", "⭐ 收藏地点"))
                .setMessage(localized("Belum ada tempat favorit tersimpan.\n\nCari lokasi lalu tekan ikon ☆ di panel rute, atau simpan posisi Anda saat ini.", "暂无收藏地点。\n\n搜索地点后点击路线面板中的 ☆，或保存当前位置。"))
                .setPositiveButton(localized("+ Simpan Posisi Ini", "+ 保存当前位置")) { _, _ -> showSaveCurrentAsFavoriteDialog() }
                .setNegativeButton(localized("Tutup", "关闭"), null)
                .show()
            return
        }
        val names = favs.map { "⭐ ${it.name}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(localized("⭐ Tempat Favorit (${favs.size})", "⭐ 收藏地点（${favs.size}）"))
            .setItems(names) { _, idx ->
                val chosen = favs[idx]
                openRoutePreview(chosen.toGeoPoint(), chosen.name)
            }
            .setPositiveButton(localized("+ Posisi Ini", "+ 当前位置")) { _, _ -> showSaveCurrentAsFavoriteDialog() }
            .setNeutralButton(localized("Hapus...", "删除…")) { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle(localized("Pilih Favorit untuk Dihapus", "选择要删除的收藏"))
                    .setItems(names) { _, idx ->
                        SavedPlacesManager.removeFavorite(this, favs[idx].name)
                        refreshQuickPlacesUI()
                        updateSaveStarUI()
                        Toast.makeText(this, localized("${favs[idx].name} dihapus", "已删除 ${favs[idx].name}"), Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(localized("Batal", "取消"), null)
                    .show()
            }
            .setNegativeButton(localized("Tutup", "关闭"), null)
            .show()
    }

    private fun showSaveCurrentAsFavoriteDialog() {
        val input = EditText(this).apply {
            hint = localized("Nama tempat (mis. Bengkel, Mall...)", "地点名称（如修车店、商场）")
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle(localized("Simpan Posisi Saat Ini", "保存当前位置"))
            .setView(input)
            .setPositiveButton(localized("Simpan", "保存")) { _, _ ->
                val name = input.text.toString().trim().ifEmpty { localized("Favorit", "收藏") }
                SavedPlacesManager.addFavorite(
                    this,
                    SavedPlace(
                        name = name,
                        subtitle = "%.5f, %.5f".format(currentLocation.latitude, currentLocation.longitude),
                        lat = currentLocation.latitude,
                        lon = currentLocation.longitude
                    )
                )
                refreshQuickPlacesUI()
                Toast.makeText(this, localized("$name disimpan ke Favorit", "已收藏 $name"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(localized("Batal", "取消"), null)
            .show()
    }

    private fun showSavePreviewPlaceDialog() {
        val dest = previewDest ?: return
        val label = previewLabel.ifBlank { localized("Lokasi Pilihan", "所选地点") }
        val alreadyFav = SavedPlacesManager.isFavorite(this, label)
        val options = arrayOf(
            if (alreadyFav) localized("🗑️ Hapus dari ⭐ Favorit", "🗑️ 取消收藏") else localized("⭐ Simpan ke Favorit", "⭐ 添加到收藏"),
            localized("🏠 Jadikan Alamat Rumah", "🏠 设为家"),
            localized("🏢 Jadikan Alamat Kantor", "🏢 设为公司")
        )
        AlertDialog.Builder(this)
            .setTitle(localized("Simpan \"$label\"", "保存“$label”"))
            .setItems(options) { _, which ->
                val place = SavedPlace(
                    name = label,
                    subtitle = "%.5f, %.5f".format(dest.latitude, dest.longitude),
                    lat = dest.latitude,
                    lon = dest.longitude
                )
                when (which) {
                    0 -> {
                        if (alreadyFav) {
                            SavedPlacesManager.removeFavorite(this, label)
                            Toast.makeText(this, localized("Dihapus dari Favorit", "已取消收藏"), Toast.LENGTH_SHORT).show()
                        } else {
                            SavedPlacesManager.addFavorite(this, place)
                            Toast.makeText(this, localized("Disimpan ke Favorit ⭐", "已收藏 ⭐"), Toast.LENGTH_SHORT).show()
                        }
                    }
                    1 -> {
                        SavedPlacesManager.setHome(this, place)
                        Toast.makeText(this, localized("Alamat Rumah disimpan 🏠", "已保存家庭地址 🏠"), Toast.LENGTH_SHORT).show()
                    }
                    2 -> {
                        SavedPlacesManager.setWork(this, place)
                        Toast.makeText(this, localized("Alamat Kantor disimpan 🏢", "已保存公司地址 🏢"), Toast.LENGTH_SHORT).show()
                    }
                }
                refreshQuickPlacesUI()
                updateSaveStarUI()
            }
            .show()
    }

    private fun updateSaveStarUI() {
        val label = previewLabel
        val isSaved = label.isNotBlank() && (
            SavedPlacesManager.isFavorite(this, label) ||
                SavedPlacesManager.getHome(this)?.name.equals(label, ignoreCase = true) ||
                SavedPlacesManager.getWork(this)?.name.equals(label, ignoreCase = true)
            )
        btnSavePlace.text = if (isSaved) "★" else "☆"
    }

    private fun setupActionButtons() {
        btnMapTheme.setOnClickListener {
            darkMapMode = !darkMapMode
            applyMapTheme()
            Toast.makeText(
                this,
                if (darkMapMode) localized("Mode Peta Gelap AMOLED (HP & Jam)", "已切换到 AMOLED 深色地图（手机和手表）") else localized("Mode Peta Terang (HP & Jam)", "已切换到浅色地图（手机和手表）"),
                Toast.LENGTH_SHORT
            ).show()
            pushPayload(active = isNavigating, forceMapRender = true)
        }

        btnCompassLock.setOnClickListener {
            setNorthUpLockedState(!northUpLocked, showToast = true)
        }

        btnTilt3D.setOnClickListener {
            is3DPerspectiveEnabled = !is3DPerspectiveEnabled
            if (is3DPerspectiveEnabled && northUpLocked) {
                northUpLocked = false
                SavedPlacesManager.setNorthUpLocked(this, false)
                updateCompassLockUI()
            }
            updateTilt3DButtonUI()
            applyPhone3DPerspective(is3DPerspectiveEnabled, animate = true)
            Toast.makeText(
                this,
                if (is3DPerspectiveEnabled) localized("🧊 Mode Peta 3D Miring aktif (HP & Jam)", "🧊 已开启 3D 倾斜地图（手机和手表）") else localized("🗺️ Mode Peta 2D Datar aktif (HP & Jam)", "🗺️ 已开启 2D 平面地图（手机和手表）"),
                Toast.LENGTH_SHORT
            ).show()
            pushPayload(active = isNavigating, forceMapRender = true)
        }

        findViewById<View>(R.id.btnMyLocation).setOnClickListener {
            requestPermissionsAndStart()
            mapView.controller.animateTo(currentLocation)
            mapView.controller.setZoom(17.0)
            if (!hasLocationFix) {
                Toast.makeText(this, localized("Menunggu sinyal GPS/Jaringan...", "等待 GPS 或网络信号…"), Toast.LENGTH_SHORT).show()
            }
        }

        btnSettings.setOnClickListener {
            showSettingsDialog()
        }

        findViewById<View>(R.id.btnGuide).setOnClickListener {
            showGuideDialog()
        }

        btnVoiceToggle.setOnClickListener {
            voiceEnabled = !voiceEnabled
            btnVoiceToggle.text = if (voiceEnabled) "🔊" else "🔇"
            Toast.makeText(this, if (voiceEnabled) localized("Suara navigasi aktif", "已开启语音导航") else localized("Suara dibisukan", "已静音"), Toast.LENGTH_SHORT).show()
        }

        btnSavePlace.setOnClickListener {
            showSavePreviewPlaceDialog()
        }

        btnDownloadRouteOffline.setOnClickListener {
            val route = previewRoutes.getOrNull(selectedRouteIdx)
            if (route == null || route.geometry.isEmpty()) {
                Toast.makeText(this, localized("Tunggu rute selesai dihitung", "请等待路线计算完成"), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            startOfflineDownloadDialog(localized("Unduh Peta Sepanjang Rute", "下载沿途地图")) { onProgress ->
                NavMapRenderer.downloadOfflineRoute(route.geometry, onProgress = onProgress)
            }
        }

        findViewById<View>(R.id.btnClosePreview).setOnClickListener {
            closePreview()
        }

        findViewById<Button>(R.id.btnStartNav).setOnClickListener {
            startActiveNavigation()
        }

        findViewById<Button>(R.id.btnShowSteps).setOnClickListener {
            val route = previewRoutes.getOrNull(selectedRouteIdx) ?: return@setOnClickListener
            val items = route.steps.mapIndexed { idx, s ->
                "${idx + 1}. ${s.instruction} (${formatDistance(s.distanceMeters)})"
            }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle(localized("Daftar Belokan (${route.mode.label})", "转向列表（${route.mode.label}）"))
                .setItems(items, null)
                .setPositiveButton(localized("Tutup", "关闭"), null)
                .show()
        }

        findViewById<Button>(R.id.btnStopNav).setOnClickListener {
            stopActiveNavigation()
        }

        btnHeadingBack.setOnClickListener {
            triggerHeadingBack(auto = false)
        }
    }

    private fun speedLimitLabel(setting: Int): String = when {
        setting < 0 -> localized("Otomatis (Data Jalan)", "自动（道路数据）")
        setting == 0 -> localized("Nonaktif", "已关闭")
        else -> localized("$setting km/j", "$setting km/h")
    }

    private fun addWatchAlertSettings(container: LinearLayout) {
        fun refresh() = pushPayload(active = isNavigating, skipMapRender = true)
        fun choice(key: String, title: String, values: List<Int>, labels: List<String>, default: Int): Button {
            val button = Button(this)
            fun selected() = values.indexOf(watchPrefs.getInt(key, default)).coerceAtLeast(0)
            fun update() { button.text = "$title · ${labels[selected()]}" }
            update()
            button.setOnClickListener {
                AlertDialog.Builder(this).setTitle(title)
                    .setSingleChoiceItems(labels.toTypedArray(), selected()) { dialog, index ->
                        watchPrefs.edit().putInt(key, values[index]).apply()
                        update()
                        refresh()
                        dialog.dismiss()
                    }.show()
            }
            return button
        }
        val strength = choice("strength", localized("Intensitas getaran", "振动强度"), listOf(1, 2, 3),
            listOf(localized("Lemah", "弱"), localized("Sedang", "中"), localized("Kuat", "强")), 3)
        val meters = listOf(30, 50, 80, 100, 150, 200)
        val distance = choice("distance", localized("Jarak sebelum belokan", "转弯提前提醒距离"),
            meters, meters.map { localized("$it m", "$it 米") }, 50)
        val toggle = Switch(this).apply {
            text = localized("Getaran navigasi Amazfit", "Amazfit 手表导航振动")
            isChecked = watchPrefs.getBoolean("enabled", true)
            strength.isEnabled = isChecked
            distance.isEnabled = isChecked
            setOnCheckedChangeListener { _, checked ->
                watchPrefs.edit().putBoolean("enabled", checked).apply()
                strength.isEnabled = checked
                distance.isEnabled = checked
                refresh()
            }
        }
        container.addView(toggle)
        container.addView(strength)
        container.addView(distance)
    }

    private fun showSettingsDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }

        // 0. Smart Battery Saver: Auto Screen Off & Wake-on-Turn
        val tvBatteryTitle = TextView(this).apply {
            text = localized("⌚ Layar jam", "⌚ 手表显示")
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val swWatchAlwaysOn = Switch(this).apply {
            text = localized("Layar jam selalu menyala", "手表屏幕常亮")
            isChecked = !SavedPlacesManager.isAutoScreenOffEnabled(this@MainActivity)
            setPadding(0, dp(4), 0, dp(2))
            setOnCheckedChangeListener { _, checked ->
                SavedPlacesManager.setAutoScreenOffEnabled(this@MainActivity, !checked)
                pushPayload(active = isNavigating, forceMapRender = false)
                Toast.makeText(
                    this@MainActivity,
                    if (!checked) localized("Auto Screen Off aktif: layar bangun saat mau belok", "已开启自动息屏，临近转弯时亮屏") else localized("Layar jam selalu menyala (Always-On)", "手表屏幕常亮"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        val tvBatteryHint = TextView(this).apply {
            text = localized("Selama navigasi, layar jam tetap menyala dan memakai lebih banyak baterai. Nonaktifkan untuk menghemat daya.", "导航时手表屏幕保持常亮，耗电量会增加。关闭后恢复自动息屏，导航提醒时亮屏。")
            textSize = 12f
            alpha = 0.78f
            setPadding(0, 0, 0, dp(12))
        }
        container.addView(tvBatteryTitle)
        container.addView(swWatchAlwaysOn)
        container.addView(tvBatteryHint)
        addWatchAlertSettings(container)

        // 1. Speed limit row
        val tvSpeedTitle = TextView(this).apply {
            text = localized("🚨 Peringatan Batas Kecepatan", "🚨 超速提醒")
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val btnSpeedMode = Button(this).apply {
            text = localized("Batas: ${speedLimitLabel(SavedPlacesManager.getSpeedLimitSetting(this@MainActivity))}", "限速 ${speedLimitLabel(SavedPlacesManager.getSpeedLimitSetting(this@MainActivity))}")
        }
        btnSpeedMode.setOnClickListener {
            val values = intArrayOf(-1, 40, 50, 60, 80, 100, 0)
            val labels = values.map { speedLimitLabel(it) }.toTypedArray()
            val currentIdx = values.indexOf(SavedPlacesManager.getSpeedLimitSetting(this)).coerceAtLeast(0)
            AlertDialog.Builder(this)
                .setTitle(localized("Pilih Batas Kecepatan", "选择限速"))
                .setSingleChoiceItems(labels, currentIdx) { dlg, which ->
                    SavedPlacesManager.setSpeedLimitSetting(this, values[which])
                    btnSpeedMode.text = localized("Batas: ${speedLimitLabel(values[which])}", "限速 ${speedLimitLabel(values[which])}")
                    pushPayload(active = isNavigating, forceMapRender = false)
                    dlg.dismiss()
                }
                .setNegativeButton(localized("Batal", "取消"), null)
                .show()
        }

        // 2. Huawei Watch (Fit 5 / Fit 3-4 / GT 3-6 / Watch 3-6) Wear Engine section
        val tvHuaweiTitle = TextView(this).apply {
            text = localized("⌚ Huawei Watch (Fit 5 / GT / Watch — Wear Engine)", "⌚ 华为手表（Fit 5 / GT / Watch）")
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, dp(14), 0, dp(2))
        }
        val tvHuaweiStatus = TextView(this).apply {
            text = localized("Status: ${HuaweiWearBridge.getLastStatus()}", "状态：${HuaweiWearBridge.getLastStatus()}")
            textSize = 12f
            alpha = 0.85f
            setPadding(0, 0, 0, dp(4))
        }
        val swHuawei = Switch(this).apply {
            text = localized("Aktifkan Peta Full-Screen Huawei Watch", "开启华为手表全屏地图")
            isChecked = SavedPlacesManager.isHuaweiEnabled(this@MainActivity)
            setPadding(0, dp(4), 0, dp(4))
            setOnCheckedChangeListener { _, checked ->
                SavedPlacesManager.setHuaweiEnabled(this@MainActivity, checked)
                if (checked) {
                    tvHuaweiStatus.text = localized("Status: Menghubungkan ke Huawei Health...", "状态：正在连接华为运动健康…")
                    HuaweiWearBridge.connectAndAuthorize(this@MainActivity) { _, msg ->
                        runOnUiThread {
                            tvHuaweiStatus.text = localized("Status: $msg", "状态：$msg")
                            refreshStatusLabels()
                        }
                    }
                } else {
                    HuaweiWearBridge.release()
                    tvHuaweiStatus.text = localized("Status: Nonaktif", "状态：已关闭")
                    refreshStatusLabels()
                }
            }
        }
        val btnHuaweiConfig = Button(this).apply {
            text = localized("🔧 Atur Package / Fingerprint & Hubungkan Huawei", "🔧 设置包名和指纹并连接华为手表")
        }

        // 3. Universal / Legacy Watch turn notifications toggle
        val swGtr1 = Switch(this).apply {
            text = localized("🔔 Notifikasi Universal (Redmi Watch / Mi Band / GTR 1)", "🔔 通用通知（Redmi Watch / 小米手环 / GTR 1）")
            isChecked = SavedPlacesManager.isGtr1NotifEnabled(this@MainActivity)
            setPadding(0, dp(14), 0, dp(4))
            setOnCheckedChangeListener { _, checked ->
                SavedPlacesManager.setGtr1NotifEnabled(this@MainActivity, checked)
                if (checked) {
                    Toast.makeText(
                        this@MainActivity,
                        localized("Aktif! Izinkan 'Amazfit Nav' di Mi Fitness / Zepp / Huawei Health → Notifikasi Aplikasi", "已开启，请在小米运动健康、Zepp 或华为运动健康的应用通知中允许 Amazfit 导航。"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        val tvGtr1Hint = TextView(this).apply {
            text = localized("Mengirim kartu notifikasi belokan + ETA + sisa jarak + elevasi & waypoint ke Redmi Watch 3 Active, Mi Band, Amazfit GTR 1/2, Garmin, dll.", "向 Redmi Watch 3 Active、小米手环、Amazfit GTR 1/2、佳明等设备发送转向、预计到达时间、剩余距离、海拔和途经点通知。")
            textSize = 12f
            alpha = 0.78f
            setPadding(0, 0, 0, dp(14))
        }

        // 4. Offline Maps cache section
        val (tileCount, sizeMb) = NavMapRenderer.getOfflineCacheStats()
        val tvOfflineTitle = TextView(this).apply {
            text = localized("📥 Peta Offline (HP, Amazfit & Huawei)", "📥 离线地图（手机、Amazfit 和华为手表）")
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val tvOfflineStats = TextView(this).apply {
            text = String.format(Locale.US, localized("Tersimpan: %d tile (%.1f MB) — berbagi cache HP & Jam", "已缓存 %d 张地图瓦片（%.1f MB），手机与手表共享"), tileCount, sizeMb)
            textSize = 12f
            setPadding(0, dp(4), 0, dp(8))
        }
        val btnDownloadArea = Button(this).apply {
            text = localized("📥 Unduh Area Sekitar (Radius 3.5 km)", "📥 下载周边地图（半径 3.5 公里）")
        }
        val btnClearCache = Button(this).apply {
            text = localized("🗑️ Hapus Cache Peta Offline", "🗑️ 清除离线地图缓存")
        }

        container.addView(tvSpeedTitle)
        container.addView(btnSpeedMode)
        container.addView(tvHuaweiTitle)
        container.addView(tvHuaweiStatus)
        container.addView(swHuawei)
        container.addView(btnHuaweiConfig)
        container.addView(swGtr1)
        container.addView(tvGtr1Hint)
        container.addView(tvOfflineTitle)
        container.addView(tvOfflineStats)
        container.addView(btnDownloadArea)
        container.addView(btnClearCache)

        val scroll = ScrollView(this).apply { addView(container) }
        val dialog = AlertDialog.Builder(this)
            .setTitle(localized("⚙️ Pengaturan & Peta Offline (v3.0)", "⚙️ 设置与离线地图"))
            .setView(scroll)
            .setPositiveButton(localized("Tutup", "关闭"), null)
            .create()

        btnHuaweiConfig.setOnClickListener {
            showHuaweiConfigDialog {
                tvHuaweiStatus.text = localized("Status: ${HuaweiWearBridge.getLastStatus()}", "状态：${HuaweiWearBridge.getLastStatus()}")
                swHuawei.isChecked = SavedPlacesManager.isHuaweiEnabled(this)
                refreshStatusLabels()
            }
        }

        btnDownloadArea.setOnClickListener {
            dialog.dismiss()
            val center = GeoPoint(mapView.mapCenter.latitude, mapView.mapCenter.longitude)
            startOfflineDownloadDialog(localized("Mengunduh Area Sekitar (3.5 km)", "正在下载周边地图（3.5 公里）")) { onProgress ->
                NavMapRenderer.downloadOfflineArea(center, radiusKm = 3.5, onProgress = onProgress)
            }
        }

        btnClearCache.setOnClickListener {
            NavMapRenderer.clearOfflineCache()
            mapView.tileProvider.clearTileCache()
            tvOfflineStats.text = localized("Tersimpan: 0 tile (0.0 MB) — cache dibersihkan", "已清空缓存（0 MB）")
            Toast.makeText(this, localized("Cache peta offline dihapus", "已清除离线地图缓存"), Toast.LENGTH_SHORT).show()
        }

        dialog.show()
    }

    private fun showHuaweiConfigDialog(onUpdated: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(8))
        }
        val tvPkg = TextView(this).apply { text = localized("Bundle / Package Name App Jam Huawei:", "华为手表应用包名") }
        val etPkg = EditText(this).apply {
            setText(SavedPlacesManager.getHuaweiWatchPkg(this@MainActivity))
            hint = "id.amazfit.navcompanion"
            setSingleLine(true)
        }
        val tvFp = TextView(this).apply {
            text = localized("Fingerprint (Lite Wearable) atau App ID (HarmonyOS 5+):", "证书指纹（轻量穿戴）或应用 ID（HarmonyOS 5+）")
            setPadding(0, dp(10), 0, 0)
        }
        val etFp = EditText(this).apply {
            setText(SavedPlacesManager.getHuaweiWatchFingerprint(this@MainActivity))
            hint = localized("Tempel fingerprint / App ID dari AppGallery Connect", "粘贴 AppGallery Connect 中的指纹或应用 ID")
        }
        val tvNote = TextView(this).apply {
            text = localized("Pastikan Huawei Health terhubung ke jam (Fit 5 / GT / Watch) dan aplikasi jam sudah terpasang dari DevEco Studio.", "请确认华为运动健康已连接手表，并已通过 DevEco Studio 安装手表应用。")
            textSize = 12f
            alpha = 0.78f
            setPadding(0, dp(8), 0, 0)
        }
        box.addView(tvPkg)
        box.addView(etPkg)
        box.addView(tvFp)
        box.addView(etFp)
        box.addView(tvNote)

        AlertDialog.Builder(this)
            .setTitle(localized("⌚ Konfigurasi Huawei Watch", "⌚ 华为手表设置"))
            .setView(box)
            .setPositiveButton(localized("Simpan & Hubungkan", "保存并连接")) { _, _ ->
                SavedPlacesManager.setHuaweiWatchPkg(this, etPkg.text.toString())
                SavedPlacesManager.setHuaweiWatchFingerprint(this, etFp.text.toString())
                SavedPlacesManager.setHuaweiEnabled(this, true)
                HuaweiWearBridge.connectAndAuthorize(this) { _, msg ->
                    runOnUiThread {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        onUpdated()
                    }
                }
            }
            .setNegativeButton(localized("Batal", "取消"), null)
            .show()
    }

    private fun startOfflineDownloadDialog(
        title: String,
        task: ((Int, Int) -> Unit) -> Pair<Int, Int>
    ) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }
        val tvProg = TextView(this).apply {
            text = localized("Menyiapkan daftar peta offline...", "正在准备离线地图列表…")
            textSize = 14f
        }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progress = 0
            setPadding(0, dp(10), 0, dp(6))
        }
        box.addView(tvProg)
        box.addView(bar)

        val dlg = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setCancelable(false)
            .setNegativeButton(localized("Batal", "取消")) { _, _ ->
                NavMapRenderer.cancelOfflineDownload()
            }
            .create()
        dlg.show()

        thread(isDaemon = true, name = "OfflineTileDownloader") {
            val (ok, total) = task { done, tot ->
                runOnUiThread {
                    if (!isFinishing && dlg.isShowing) {
                        val pct = if (tot > 0) (done * 100 / tot) else 0
                        bar.progress = pct
                        tvProg.text = localized("Mengunduh $done / $tot tile ($pct%)...", "正在下载地图 $done / $tot（$pct%）…")
                    }
                }
            }
            runOnUiThread {
                if (dlg.isShowing) dlg.dismiss()
                mapView.invalidate()
                Toast.makeText(
                    this,
                    localized("Peta offline siap: $ok / $total tile tersimpan (HP & Jam)", "离线地图已就绪，已保存 $ok / $total 张瓦片（手机和手表）"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun fetchAutocomplete(query: String) {
        val seq = ++searchRequestSeq
        thread {
            val bias = if (hasLocationFix) currentLocation else null
            val list = OsmRouter.searchSuggestions(query, bias, limit = 6)
            runOnUiThread {
                if (seq != searchRequestSeq || isNavigating) return@runOnUiThread
                suggestions.clear()
                suggestions.addAll(list)
                suggestionAdapter.notifyDataSetChanged()
                lvSuggestions.visibility = if (suggestions.isNotEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun executeDirectSearch() {
        hideKeyboard()
        val q = etSearch.text.toString().trim()
        if (q.isEmpty()) {
            Toast.makeText(this, localized("Ketik tujuan terlebih dahulu", "请先输入目的地"), Toast.LENGTH_SHORT).show()
            return
        }
        if (suggestions.isNotEmpty()) {
            val first = suggestions[0]
            lvSuggestions.visibility = View.GONE
            saveRecentPlace(first)
            openRoutePreview(first.location, first.name)
            return
        }
        Toast.makeText(this, localized("Mencari \"$q\"...", "正在搜索“$q”…"), Toast.LENGTH_SHORT).show()
        thread {
            val bias = if (hasLocationFix) currentLocation else null
            val list = OsmRouter.searchSuggestions(q, bias, limit = 5)
            runOnUiThread {
                if (list.isEmpty()) {
                    Toast.makeText(this, localized("Lokasi \"$q\" tidak ditemukan", "未找到“$q”"), Toast.LENGTH_SHORT).show()
                } else {
                    lvSuggestions.visibility = View.GONE
                    val first = list[0]
                    saveRecentPlace(first)
                    openRoutePreview(first.location, first.name)
                }
            }
        }
    }

    private fun openRoutePreview(dest: GeoPoint, label: String) {
        viaPoints.clear()
        viaLabels.clear()
        updateAddStopButtonUI()
        previewDest = dest
        previewLabel = label
        tvPreviewTitle.text = label
        updateSaveStarUI()
        tvPreviewSummary.text = localized("Menghitung rute (${selectedMode.label})...", "正在规划路线（${selectedMode.label}）…")
        tvPreviewNote.text = if (selectedMode == VehicleMode.MOTORCYCLE) localized("Menghindari jalan tol otomatis", "自动避开收费路段") else localized("Mencari rute terbaik...", "正在寻找最佳路线…")
        altRoutesContainer.removeAllViews()
        idleBottomBar.visibility = View.GONE
        routePreviewSheet.visibility = View.VISIBLE
        recalculatePreviewRoute()
        fetchAndShowDestinationWeather(dest)
    }

    private fun recalculatePreviewRoute() {
        val dest = previewDest ?: return
        val mode = selectedMode
        val noTolls = avoidTolls || mode == VehicleMode.MOTORCYCLE
        val stopsCopy = viaPoints.toList()
        val stopNamesCopy = viaLabels.toList()
        tvPreviewSummary.text = localized("Menghitung rute ${mode.label}...", "正在规划${mode.label}路线…")
        thread {
            val rawRoutes = OsmRouter.fetchRoutes(currentLocation, dest, mode, noTolls, stopsCopy)
            // Enrich primary route with real terrain elevation profile + multi-stop waypoints
            val routes = if (rawRoutes.isNotEmpty()) {
                val baseEnriched = GpxAndElevationManager.enrichRouteWithElevation(rawRoutes.first())
                val enrichedFirst = if (stopsCopy.isNotEmpty()) {
                    val stopWps = stopsCopy.mapIndexed { idx, pt ->
                        val (si, _) = OsmRouter.findClosestPoint(pt, baseEnriched.geometry)
                        RouteWaypoint(
                            name = stopNamesCopy.getOrElse(idx) { localized("Singgah ${idx + 1}", "途经点 ${idx + 1}") },
                            location = pt,
                            elevationM = baseEnriched.elevations.getOrElse(si) { Double.NaN },
                            shapeIndex = si
                        )
                    }.sortedBy { it.shapeIndex }
                    baseEnriched.copy(waypoints = (stopWps + baseEnriched.waypoints).sortedBy { it.shapeIndex })
                } else {
                    baseEnriched
                }
                listOf(enrichedFirst) + rawRoutes.drop(1)
            } else {
                emptyList()
            }
            runOnUiThread {
                if (previewDest != dest) return@runOnUiThread
                if (routes.isEmpty()) {
                    tvPreviewSummary.text = localized("Rute tidak ditemukan", "未找到路线")
                    tvPreviewNote.text = localized("Coba ubah titik tujuan atau jenis kendaraan", "请尝试更换目的地或出行方式")
                    clearRouteOverlays()
                    return@runOnUiThread
                }
                previewRoutes = routes
                selectedRouteIdx = 0
                renderPreviewRoutesOnMap()
                updatePreviewSummaryUI()
            }
        }
    }

    private fun renderPreviewRoutesOnMap() {
        clearRouteOverlays()
        val dest = previewDest ?: return

        // Draw alternate routes first in muted gray, then selected route on top in bright cyan/blue
        previewRoutes.forEachIndexed { index, r ->
            if (index != selectedRouteIdx) {
                val line = Polyline().apply {
                    setPoints(r.geometry)
                    outlinePaint.color = Color.parseColor("#627D98")
                    outlinePaint.strokeWidth = 9f
                }
                routeLines.add(line)
                mapView.overlays.add(line)
            }
        }
        previewRoutes.getOrNull(selectedRouteIdx)?.let { selected ->
            val line = Polyline().apply {
                setPoints(selected.geometry)
                outlinePaint.color = if (darkMapMode) Color.parseColor("#00E5FF") else Color.parseColor("#1A73E8")
                outlinePaint.strokeWidth = 13f
            }
            routeLines.add(line)
            mapView.overlays.add(line)

            // Draw waypoint markers (e.g. Summit, Pos 1, Start)
            for (wp in selected.waypoints) {
                val m = Marker(mapView).apply {
                    position = wp.location
                    title = if (!wp.elevationM.isNaN()) "${wp.name} (${wp.elevationM.roundToInt()} m)" else wp.name
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                waypointMarkers.add(m)
                mapView.overlays.add(m)
            }

            if (selected.geometry.size >= 2) {
                val box = BoundingBox.fromGeoPoints(selected.geometry)
                mapView.zoomToBoundingBox(box, true, 160)
            }
        }

        destMarker?.let { mapView.overlays.remove(it) }
        destMarker = Marker(mapView).apply {
            position = dest
            title = previewLabel
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        mapView.overlays.add(destMarker)
        mapView.invalidate()
    }

    private fun updatePreviewSummaryUI() {
        val route = previewRoutes.getOrNull(selectedRouteIdx) ?: return
        val etaStr = formatDuration(route.totalDurationSeconds)
        val distStr = formatDistance(route.totalDistanceMeters)
        val arrivalStr = formatArrivalClock(route.totalDurationSeconds)
        val elevInfo = GpxAndElevationManager.computeElevationAhead(route, 0)
        val climbSuffix = if (elevInfo.hasElevation && elevInfo.climbAheadM > 5) "  •  ↑${elevInfo.climbAheadM}m" else ""
        tvPreviewSummary.text = localized("$etaStr  •  $distStr$climbSuffix  (Tiba $arrivalStr)", "$etaStr • $distStr$climbSuffix（$arrivalStr 到达）")

        val modeHint = when (route.mode) {
            VehicleMode.MOTORCYCLE -> localized("Rute Motor (Bebas Tol)", "摩托车路线（避开收费路段）")
            VehicleMode.CAR -> if (avoidTolls) localized("Rute Mobil (Hindari Tol)", "驾车路线（避开收费路段）") else localized("Rute Mobil (Via Jalan Utama/Tol)", "驾车路线（主干道或收费路段）")
            VehicleMode.BIKE -> localized("Mode Bersepeda / Gowes (Jalur Tenang + ClimbPro)", "骑行路线（安静路段和 ClimbPro）")
            VehicleMode.WALK -> localized("Rute Jalan Kaki (Trotoar & Jalur Pejalan)", "步行路线（人行道和步道）")
            VehicleMode.HIKE -> localized("Mode Hiking & Trail (Elevasi + Waypoint + Heading Back)", "徒步越野（海拔、途经点和返航）")
            VehicleMode.BUS -> localized("Koridor Bus / Jalan Arteri Utama", "公交走廊和主干道")
        }
        val wpNote = if (route.waypoints.isNotEmpty()) localized(" • ${route.waypoints.size} waypoint", " • ${route.waypoints.size} 个途经点") else ""
        tvPreviewNote.text = "$modeHint • ${route.engineUsed}$wpNote"

        altRoutesContainer.removeAllViews()
        if (previewRoutes.size > 1) {
            previewRoutes.forEachIndexed { idx, r ->
                val chip = TextView(this).apply {
                    text = localized("Rute ${idx + 1} (${formatDuration(r.totalDurationSeconds)})", "路线 ${idx + 1}（${formatDuration(r.totalDurationSeconds)}）")
                    textSize = 11f
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    val isSel = idx == selectedRouteIdx
                    setBackgroundResource(if (isSel) R.drawable.bg_chip_active else R.drawable.bg_chip_idle)
                    setTextColor(if (isSel) Color.parseColor("#0B0F14") else Color.parseColor("#D9E2EC"))
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    if (idx > 0) lp.marginStart = dp(6)
                    layoutParams = lp
                    setOnClickListener {
                        selectedRouteIdx = idx
                        renderPreviewRoutesOnMap()
                        updatePreviewSummaryUI()
                    }
                }
                altRoutesContainer.addView(chip)
            }
        }
    }

    private fun closePreview() {
        viaPoints.clear()
        viaLabels.clear()
        updateAddStopButtonUI()
        tvPreviewWeather.visibility = View.GONE
        previewDest = null
        previewRoutes = emptyList()
        clearRouteOverlays()
        destMarker?.let { mapView.overlays.remove(it) }
        destMarker = null
        mapView.invalidate()
        routePreviewSheet.visibility = View.GONE
        idleBottomBar.visibility = View.VISIBLE
    }

    private fun startActiveNavigation() {
        val route = previewRoutes.getOrNull(selectedRouteIdx) ?: return
        val dest = previewDest ?: return

        watchAlerts.start()
        activeRoute = route
        activeDestination = dest
        activeDestLabel = previewLabel
        currentStepIndex = 0
        isNavigating = true
        lastSpokenKey = ""
        lastGtr1Key = ""
        maxRouteProgressMeters = 0.0
        reverseMotionStreak = 0
        lastClosestRouteIdx = 0
        isHeadingBackMode = route.isHeadingBack
        lastTurnStepIdx = -1
        currentStepInitialDist = 200.0
        hasShownArrivalReport = false
        if (!TripRecorder.isRecording) {
            TripRecorder.start()
            autoRecordedThisNav = true
            btnRecordTrip.text = localized("⏹️ Stop", "⏹️ 停止")
            btnRecordTrip.setTextColor(Color.parseColor("#00FF88"))
        }
        btnHeadingBack.text = if (isHeadingBackMode) localized("↩️ Balik ✓", "↩️ 返航 ✓") else localized("🔄 Balik", "🔄 返航")

        searchCard.visibility = View.GONE
        quickPlacesBar.visibility = View.GONE
        lvSuggestions.visibility = View.GONE
        routePreviewSheet.visibility = View.GONE
        idleBottomBar.visibility = View.GONE
        navTopBanner.visibility = View.VISIBLE
        activeNavBottomBar.visibility = View.VISIBLE

        renderPreviewRoutesOnMap()
        mapView.controller.setZoom(17.5)
        mapView.controller.animateTo(currentLocation)
        applyPhone3DPerspective(is3DPerspectiveEnabled && !northUpLocked, animate = true)

        startNavServiceSafely(localized("Navigasi (${route.mode.shortLabel}) ke $activeDestLabel", "${route.mode.shortLabel}导航至$activeDestLabel"))
        speak(localized("Memulai navigasi ${route.mode.label} menuju $activeDestLabel", "开始${route.mode.label}导航，前往$activeDestLabel"))
        pushPayload(active = true, forceMapRender = true)
    }

    private fun triggerHeadingBack(auto: Boolean) {
        val route = activeRoute ?: return
        if (isHeadingBackMode) {
            if (!auto) {
                Toast.makeText(this, localized("Sudah dalam mode Heading Back menuju Start", "正在返回起点"), Toast.LENGTH_SHORT).show()
            }
            return
        }
        val (closestIdx, _) = OsmRouter.findClosestPoint(currentLocation, route.geometry)
        if (closestIdx < 2) {
            if (!auto) {
                runOnUiThread {
                    Toast.makeText(this, localized("Anda masih berada di dekat titik Start", "您仍在起点附近"), Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        val reversed = GpxAndElevationManager.buildHeadingBackRoute(route, closestIdx)
        watchAlerts.start()
        activeRoute = reversed
        activeDestination = reversed.geometry.last()
        activeDestLabel = localized("Start", "起点")
        previewRoutes = listOf(reversed)
        selectedRouteIdx = 0
        currentStepIndex = 0
        isHeadingBackMode = true
        maxRouteProgressMeters = 0.0
        reverseMotionStreak = 0
        lastClosestRouteIdx = 0
        lastTurnStepIdx = -1
        lastWakeAlertMs = System.currentTimeMillis()

        runOnUiThread {
            btnHeadingBack.text = localized("↩️ Balik ✓", "↩️ 返航 ✓")
            renderPreviewRoutesOnMap()
            Toast.makeText(
                this,
                if (auto) localized("↩️ Terdeteksi balik arah — memandu kembali ke Start", "↩️ 检测到掉头，正在引导您返回起点") else localized("↩️ Mode Heading Back aktif — memandu ke Start", "↩️ 已开启返航，正在引导您返回起点"),
                Toast.LENGTH_LONG
            ).show()
        }
        speak(localized("Balik arah, memandu kembali ke titik awal", "请掉头，返回起点"))
        sendGtr1Notification(localized("[U] HEADING BACK", "[U] 返航"), localized("Memandu kembali ke titik Start", "正在返回起点"))
        pushPayload(active = true, forceMapRender = true)
    }

    private fun stopActiveNavigation() {
        if (autoRecordedThisNav && TripRecorder.isRecording && !hasShownArrivalReport) {
            hasShownArrivalReport = true
            finalizeTripAndOpenReportIfEligible(minDistMeters = 150.0, minPoints = 5)
        }
        isNavigating = false
        pendingNavUi = null
        activeRoute = null
        activeDestination = null
        activeDestLabel = ""
        isHeadingBackMode = false
        maxRouteProgressMeters = 0.0
        reverseMotionStreak = 0
        viaPoints.clear()
        viaLabels.clear()
        updateAddStopButtonUI()
        tvPreviewWeather.visibility = View.GONE
        previewDest = null
        previewRoutes = emptyList()
        clearRouteOverlays()
        destMarker?.let { mapView.overlays.remove(it) }
        destMarker = null
        mapView.mapOrientation = 0f
        applyPhone3DPerspective(false, animate = true)
        mapView.invalidate()

        navTopBanner.visibility = View.GONE
        tvPhoneSpeedLimit.visibility = View.GONE
        activeNavBottomBar.visibility = View.GONE
        routePreviewSheet.visibility = View.GONE
        searchCard.visibility = View.VISIBLE
        quickPlacesBar.visibility = View.VISIBLE
        idleBottomBar.visibility = View.VISIBLE

        pushPayload(active = false, forceMapRender = true)
        NavForegroundService.stop(this)
        NavLocalServer.start()
        refreshStatusLabels()
    }

    private fun clearRouteOverlays() {
        for (line in routeLines) {
            mapView.overlays.remove(line)
        }
        routeLines.clear()
        for (m in waypointMarkers) {
            mapView.overlays.remove(m)
        }
        waypointMarkers.clear()
    }

    override fun onLocationChanged(location: Location) {
        // GPS, fused and passive providers can deliver a copy of the same fix.
        // Keep corrections and any changes to accuracy, altitude, speed or course.
        val previous = lastFix
        if (previous != null && location.elapsedRealtimeNanos > 0L &&
            previous.elapsedRealtimeNanos == location.elapsedRealtimeNanos &&
            previous.latitude == location.latitude && previous.longitude == location.longitude &&
            previous.hasAccuracy() == location.hasAccuracy() && previous.accuracy == location.accuracy &&
            previous.hasSpeed() == location.hasSpeed() && previous.speed == location.speed &&
            previous.hasBearing() == location.hasBearing() && previous.bearing == location.bearing &&
            previous.hasAltitude() == location.hasAltitude() && previous.altitude == location.altitude) return
        lastFix = location
        TripRecorder.onLocation(location)
        val firstFix = !hasLocationFix
        hasLocationFix = true
        currentLocation = GeoPoint(location.latitude, location.longitude)
        val speedMs = if (location.hasSpeed()) location.speed else 0f
        currentSpeedMs = speedMs
        currentSpeedKmh = (speedMs * 3.6).toInt()
        if (location.hasBearing() && speedMs >= 1.2f) {
            currentHeading = location.bearing.toDouble()
            hasValidBearing = true
        }

        if (phoneVisible) {
            userMarker?.position = currentLocation
            if (firstFix || isNavigating) {
                mapView.controller.animateTo(currentLocation)
            }
            if (firstFix && !isNavigating && previewDest == null) {
                mapView.controller.setZoom(16.5)
            }
            mapView.invalidate()
        } else if (firstFix || isNavigating) {
            mapNeedsCenter = true
        }

        pushPayload(active = isNavigating, forceMapRender = firstFix)
        if (phoneVisible) refreshStatusLabels()
    }

    private fun computeSpeedLimitKmh(route: RouteResult, currentStep: NavStep): Int {
        val setting = SavedPlacesManager.getSpeedLimitSetting(this)
        if (setting == 0) return 0
        if (setting > 0) return setting
        if (route.mode == VehicleMode.WALK || route.mode == VehicleMode.HIKE || route.mode == VehicleMode.BIKE) return 0

        if (currentStep.durationSeconds >= 3.0 && currentStep.distanceMeters >= 30.0) {
            val estKmh = (currentStep.distanceMeters / currentStep.durationSeconds) * 3.6
            val rounded = ((estKmh / 10.0).roundToInt() * 10).coerceIn(40, 100)
            return if (route.mode == VehicleMode.MOTORCYCLE) rounded.coerceAtMost(80) else rounded
        }
        return when (route.mode) {
            VehicleMode.MOTORCYCLE, VehicleMode.BUS -> 60
            VehicleMode.CAR -> 80
            VehicleMode.WALK, VehicleMode.HIKE, VehicleMode.BIKE -> 0
        }
    }

    private fun formatPaceMinPerKm(speedMs: Float): String {
        if (speedMs < 0.35f) return "--:--"
        val secPerKm = (1000.0 / speedMs).roundToInt().coerceIn(120, 3599)
        val m = secPerKm / 60
        val s = secPerKm % 60
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    private fun pushPayload(active: Boolean, forceMapRender: Boolean = false, skipMapRender: Boolean = false) {
        val route = activeRoute
        val autoScreenOff = SavedPlacesManager.isAutoScreenOffEnabled(this)
        if (!active || route == null || route.steps.isEmpty()) {
            val idleLimit = SavedPlacesManager.getSpeedLimitSetting(this).coerceAtLeast(0)
            val idleOverspeed = idleLimit > 0 && currentSpeedKmh > idleLimit + 2
            val json = JSONObject().apply {
                put("active", false)
                put("maneuver", "straight")
                put("distanceToTurn", 0)
                put("turnProgress", 0)
                put("totalDistance", 0)
                put("etaSeconds", 0)
                put("speedKmh", currentSpeedKmh)
                put("paceText", formatPaceMinPerKm(currentSpeedMs))
                put("speedLimit", idleLimit)
                put("overspeed", idleOverspeed)
                put("streetName", "")
                put("nextStreet", "")
                put("vehicle", selectedMode.wireLabel)
                put("arrivalTime", "")
                put("zoom", watchZoom)
                put("phoneZoomId", phoneZoomId)
                put("heading", if (hasCompassHeading && currentSpeedMs < 1.5f) compassHeadingDeg else currentHeading)
                put("northUp", northUpLocked)
                put("trailMode", selectedMode == VehicleMode.HIKE || selectedMode == VehicleMode.BIKE)
                put("headingBack", false)
                put("offRoute", false)
                put("offRouteDist", 0)
                put("autoScreenOff", autoScreenOff)
                put("wakeAlert", false)
                put("nextWpName", "")
                put("nextWpDist", 0)
                put("nextWpClimb", 0)
                put("climbAhead", 0)
                put("descentAhead", 0)
                put("hasElevation", false)
                put("elevBins", JSONArray())
                put("mapSeq", NavLocalServer.getMapSeq())
                put("routePoints", JSONArray())
            }
            NavLocalServer.updatePayload(json.toString())
            HuaweiWearBridge.sendNavTelemetry(this, json)
            val idleHdg = if (hasCompassHeading && currentSpeedMs < 1.5f) compassHeadingDeg else currentHeading
            if (!skipMapRender && (forceMapRender || NavLocalServer.getMapSeq() == 0)) {
                maybeRenderMapImage(currentLocation, idleHdg, null, null, false, force = true)
            }
            return
        }

        val (closestIdx, distToRoute) = OsmRouter.findClosestPoint(currentLocation, route.geometry)
        val dest = activeDestination
        val now = System.currentTimeMillis()
        val isGpxTrail = route.engineUsed == localized("GPX Trail", "GPX 轨迹")
        // Capture the pending maneuver before the normal 30 m display advance.
        val pendingIndex = (currentStepIndex + 1).coerceAtMost(route.steps.lastIndex)
        val pending = route.steps[pendingIndex]
        val traveled = route.cumulativeMeters.getOrElse(closestIdx) { 0.0 }
        val along = route.cumulativeMeters.getOrElse(pending.shapeIndex) { traveled } - traveled
        val direct = currentLocation.distanceToAsDouble(pending.location)
        val limit = watchPrefs.getInt("distance", 50)
        watchAlerts.observe(now, pendingIndex, pending.maneuver, if (direct <= 30.0) direct else maxOf(along, direct),
            limit, distToRoute, isGpxTrail, hasLocationFix)
        if (!isGpxTrail && distToRoute > 65.0 && dest != null && (now - lastRerouteMs) > 10000L) {
            NavLocalServer.updateWatchAlert(watchAlerts.current(now))
            lastRerouteMs = now
            rerouteActive(dest)
            return
        }

        if (traveled > maxRouteProgressMeters) {
            maxRouteProgressMeters = traveled
        }

        // Auto "Heading Back" detection for Hiking / Walk trails when user turns around and walks back > 45m
        if (!isHeadingBackMode && (route.mode == VehicleMode.HIKE || route.mode == VehicleMode.WALK) &&
            maxRouteProgressMeters >= 85.0 && route.geometry.size >= 4
        ) {
            val nextV = (closestIdx + 1).coerceAtMost(route.geometry.lastIndex)
            val forwardBearing = if (nextV > closestIdx) {
                OsmRouter.bearingDegrees(route.geometry[closestIdx], route.geometry[nextV])
            } else currentHeading
            val rawAng = abs(currentHeading - forwardBearing) % 360.0
            val angDiff = if (rawAng > 180.0) 360.0 - rawAng else rawAng
            val backedUpDist = maxRouteProgressMeters - traveled

            if (backedUpDist >= 45.0 && (!hasValidBearing || angDiff >= 120.0) && closestIdx < lastClosestRouteIdx) {
                reverseMotionStreak++
                if (reverseMotionStreak >= 2) {
                    triggerHeadingBack(auto = true)
                    return
                }
            } else if (closestIdx > lastClosestRouteIdx) {
                reverseMotionStreak = 0
            }
        }
        lastClosestRouteIdx = closestIdx

        // Advance step robustly using both polyline progress & physical proximity
        for (idx in (route.steps.size - 1) downTo (currentStepIndex + 1)) {
            val step = route.steps[idx]
            if (closestIdx >= step.shapeIndex || currentLocation.distanceToAsDouble(step.location) < 30.0) {
                currentStepIndex = idx
                break
            }
        }

        val currentStep = route.steps[currentStepIndex]
        val nextStep = route.steps.getOrNull(currentStepIndex + 1) ?: currentStep

        // Accurate single-ruler polyline distance to next turn
        val nextStepCum = route.cumulativeMeters.getOrElse(nextStep.shapeIndex) { traveled }
        val polyDistToTurn = (nextStepCum - traveled).coerceAtLeast(0.0)
        val directDist = currentLocation.distanceToAsDouble(nextStep.location)
        val distToTurn = if (polyDistToTurn > 1.0) polyDistToTurn else directDist

        // Track yellow turn progress bar (0..100%)
        if (currentStepIndex != lastTurnStepIdx) {
            lastTurnStepIdx = currentStepIndex
            currentStepInitialDist = distToTurn.coerceAtLeast(60.0)
        }
        val turnProgress = (100.0 * (1.0 - (distToTurn / currentStepInitialDist.coerceAtLeast(1.0))))
            .roundToInt().coerceIn(5, 100)

        val totalGeomDist = route.cumulativeMeters.lastOrNull() ?: route.totalDistanceMeters
        val remainingDist = (totalGeomDist - traveled).coerceAtLeast(directDist)
        val progressRatio = if (totalGeomDist > 1.0) (remainingDist / totalGeomDist).coerceIn(0.0, 1.0) else 0.0
        val remainingTime = route.totalDurationSeconds * progressRatio

        var effectiveHeading = when {
            hasCompassHeading && (currentSpeedMs < 1.5f || route.mode == VehicleMode.HIKE || route.mode == VehicleMode.WALK) -> compassHeadingDeg
            hasValidBearing -> currentHeading
            hasCompassHeading -> compassHeadingDeg
            else -> currentHeading
        }
        if (!hasValidBearing && !hasCompassHeading && route.geometry.size >= 2) {
            val nextVertexIdx = (closestIdx + 1).coerceAtMost(route.geometry.lastIndex)
            if (nextVertexIdx > closestIdx) {
                effectiveHeading = OsmRouter.bearingDegrees(
                    route.geometry[closestIdx],
                    route.geometry[nextVertexIdx]
                )
            }
        }

        val speedLimitKmh = computeSpeedLimitKmh(route, currentStep)
        val overspeed = speedLimitKmh > 0 && currentSpeedKmh > speedLimitKmh + 2

        if (overspeed) {
            if (now - lastOverspeedSpeakMs > 20000L) {
                lastOverspeedSpeakMs = now
                speak(localized("Perhatian, kecepatan melebihi batas $speedLimitKmh kilometer per jam", "注意，已超过每小时 $speedLimitKmh 公里的限速"))
            }
            if (now - lastGtr1OverspeedMs > 30000L) {
                lastGtr1OverspeedMs = now
                sendGtr1Notification(
                    localized("[!] Batas $speedLimitKmh km/j", "[!] 限速 $speedLimitKmh km/h"),
                    localized("Kecepatan $currentSpeedKmh km/j - kurangi kecepatan!", "当前速度 $currentSpeedKmh km/h，请减速！")
                )
            }
        }

        val elevInfo = GpxAndElevationManager.computeElevationAhead(route, closestIdx)
        val nextWp = GpxAndElevationManager.computeNextWaypoint(route, closestIdx)
        val isTrailMode = route.mode == VehicleMode.HIKE || route.mode == VehicleMode.WALK ||
            route.mode == VehicleMode.BIKE || isHeadingBackMode

        // Off-Route Alert for offline GPX trails (when > 55m away from polyline)
        val isOffRoute = isGpxTrail && distToRoute > 55.0
        val offRouteDistM = if (isOffRoute) distToRoute.roundToInt() else 0
        if (isOffRoute && (now - lastOffRouteSpeakMs) > 25000L) {
            lastOffRouteSpeakMs = now
            speak(localized("Perhatian, Anda keluar jalur sejauh $offRouteDistM meter", "注意，已偏离路线 $offRouteDistM 米"))
            sendGtr1Notification(localized("[!] KELUAR JALUR", "[!] 偏离路线"), localized("Anda menyimpang $offRouteDistM m dari jalur GPX", "已偏离 GPX 轨迹 $offRouteDistM 米"))
        }

        // Smart Wake-on-Turn alert for Auto Screen-Off battery saver mode:
        val isTurnManeuver = nextStep.maneuver != "straight" && nextStep.maneuver != "idle"
        val wakeForTurn = (distToTurn <= 120.0 && isTurnManeuver) || distToTurn <= 40.0
        val wakeForWaypoint = nextWp != null && nextWp.distanceM <= 80
        val wakeForHeadingBack = isHeadingBackMode && (now - lastWakeAlertMs < 12000L)
        val wakeAlert = wakeForTurn || wakeForWaypoint || overspeed || wakeForHeadingBack || isOffRoute

        val maneuver = when {
            isOffRoute -> "uturn"
            isHeadingBackMode && (now - lastWakeAlertMs < 12000L) -> "uturn"
            else -> nextStep.maneuver
        }
        val displayStreet = when {
            isOffRoute -> localized("Keluar Jalur (${offRouteDistM}m)", "偏离路线（${offRouteDistM}米）")
            isHeadingBackMode && (now - lastWakeAlertMs < 12000L) -> "Heading back"
            else -> nextStep.streetName.ifBlank { nextStep.instruction }
        }
        val arrivalStr = formatArrivalClock(remainingTime)
        val miniMapPoints = OsmRouter.projectNearbyRoutePoints(
            userPos = currentLocation,
            headingDeg = effectiveHeading,
            route = route.geometry,
            closestIdx = closestIdx
        )

        val json = JSONObject().apply {
            put("active", true)
            put("vibrationEnabled", watchPrefs.getBoolean("enabled", true))
            put("vibrationStrength", watchPrefs.getInt("strength", 3))
            put("watchAlert", watchAlerts.current(now))
            put("maneuver", maneuver)
            put("distanceToTurn", distToTurn.toInt())
            put("turnProgress", turnProgress)
            put("totalDistance", remainingDist.toInt())
            put("etaSeconds", remainingTime.toInt())
            put("speedKmh", currentSpeedKmh)
            put("paceText", formatPaceMinPerKm(currentSpeedMs))
            put("speedLimit", speedLimitKmh)
            put("overspeed", overspeed)
            put("streetName", currentStep.streetName)
            put("nextStreet", displayStreet)
            put("vehicle", route.mode.wireLabel)
            put("arrivalTime", arrivalStr)
            put("zoom", watchZoom)
            put("phoneZoomId", phoneZoomId)
            put("heading", effectiveHeading)
            put("northUp", northUpLocked)
            put("trailMode", isTrailMode)
            put("headingBack", isHeadingBackMode)
            put("offRoute", isOffRoute)
            put("offRouteDist", offRouteDistM)
            put("autoScreenOff", autoScreenOff)
            put("wakeAlert", wakeAlert)
            put("nextWpName", nextWp?.name ?: "")
            put("nextWpDist", nextWp?.distanceM ?: 0)
            put("nextWpClimb", nextWp?.climbM ?: 0)
            put("climbAhead", elevInfo.climbAheadM)
            put("descentAhead", elevInfo.descentAheadM)
            put("currentEle", elevInfo.currentEleM)
            put("hasElevation", elevInfo.hasElevation)
            put("elevBins", GpxAndElevationManager.binsToJsonArray(elevInfo.bins))
            put("mapSeq", NavLocalServer.getMapSeq())
            put("routePoints", miniMapPoints)
        }
        NavLocalServer.updatePayload(json.toString())
        HuaweiWearBridge.sendNavTelemetry(this, json)

        if (!skipMapRender) {
            maybeRenderMapImage(currentLocation, effectiveHeading, route.geometry, route.waypoints, isTrailMode, forceMapRender)
        }
        handleTurnAlerts(nextStep, distToTurn, remainingDist, arrivalStr, elevInfo, nextWp)

        val updateNavUi = {
            tvNavArrow.text = maneuverGlyph(maneuver)
            tvNavDistance.text = when {
                isOffRoute -> localized("⚠️ Keluar Jalur", "⚠️ 偏离路线")
                isHeadingBackMode && (now - lastWakeAlertMs < 12000L) -> localized("Heading back", "返航")
                else -> formatDistance(distToTurn)
            }
            tvNavInstruction.text = when {
                isOffRoute -> localized("Kembali ${offRouteDistM} m ke jalur GPX", "距 GPX 轨迹 ${offRouteDistM} 米，请返回")
                nextWp != null && isTrailMode -> "${nextStep.instruction} • ${nextWp.name} (${formatDistance(nextWp.distanceM.toDouble())}, ↑${nextWp.climbM}m)"
                else -> nextStep.instruction
            }

            if (speedLimitKmh > 0) {
                tvPhoneSpeedLimit.visibility = View.VISIBLE
                tvPhoneSpeedLimit.text = speedLimitKmh.toString()
                tvPhoneSpeedLimit.setTextColor(
                    if (overspeed) Color.parseColor("#D50000") else Color.parseColor("#0B0F14")
                )
            } else {
                tvPhoneSpeedLimit.visibility = View.GONE
            }

            val climbTag = if (elevInfo.hasElevation) {
                if (isHeadingBackMode && elevInfo.descentAheadM > elevInfo.climbAheadM) " • ↓${elevInfo.descentAheadM}m"
                else " • ↑${elevInfo.climbAheadM}m"
            } else ""
            tvActiveEta.text = "${formatDuration(remainingTime)} (${formatDistance(remainingDist)})$climbTag"
            val watchLabel = when {
                NavLocalServer.isWatchConnected() && HuaweiWearBridge.isConnected() -> "⌚ Zepp+Huawei ✓"
                HuaweiWearBridge.isConnected() -> "⌚ ${HuaweiWearBridge.getDeviceName().take(12)} ✓"
                NavLocalServer.isWatchConnected() -> "⌚ Amazfit ✓"
                else -> localized("⌚ Menunggu", "⌚ 等待连接")
            }
            val speedWarn = if (overspeed) "⚠️ " else ""
            val batTag = if (autoScreenOff) " • 🔋" else ""
            tvActiveMeta.text = localized("${speedWarn}Tiba $arrivalStr • $currentSpeedKmh km/j • ${route.mode.shortLabel}$batTag • $watchLabel", "${speedWarn}$arrivalStr 到达 • $currentSpeedKmh km/h • ${route.mode.shortLabel}$batTag • $watchLabel")
            tvActiveMeta.setTextColor(
                if (overspeed) Color.parseColor("#FF5252") else Color.parseColor("#9FB3C8")
            )
        }
        runOnUiThread {
            if (activeRoute !== route || !isNavigating) return@runOnUiThread
            if (phoneVisible) updateNavUi() else pendingNavUi = updateNavUi
        }
    }

    private fun rerouteActive(dest: GeoPoint) {
        val mode = activeRoute?.mode ?: selectedMode
        val noTolls = avoidTolls || mode == VehicleMode.MOTORCYCLE
        speak(localized("Menghitung ulang rute", "正在重新规划路线"))
        thread {
            val routes = OsmRouter.fetchRoutes(currentLocation, dest, mode, noTolls)
            val bestRaw = routes.firstOrNull() ?: return@thread
            val best = GpxAndElevationManager.enrichRouteWithElevation(bestRaw)
            watchAlerts.reroute()
            activeRoute = best
            currentStepIndex = 0
            previewRoutes = listOf(best) + routes.drop(1)
            selectedRouteIdx = 0
            runOnUiThread { renderPreviewRoutesOnMap() }
            pushPayload(active = true, forceMapRender = true)
        }
    }

    private fun handleTurnAlerts(
        nextStep: NavStep,
        distToTurn: Double,
        remainingDist: Double,
        arrivalStr: String,
        elevInfo: ElevationAheadInfo,
        nextWp: NextWaypointInfo?
    ) {
        val baseKey = "${nextStep.shapeIndex}_${nextStep.maneuver}"

        // 1. Indonesian Voice Guidance (TTS)
        if (voiceEnabled && ttsReady) {
            when {
                nextStep.maneuver == "arrive" && distToTurn <= 35.0 && lastSpokenKey != "${baseKey}_arr" -> {
                    lastSpokenKey = "${baseKey}_arr"
                    speak(localized("Anda telah tiba di tujuan", "您已到达目的地"))
                }
                distToTurn <= 45.0 && lastSpokenKey != "${baseKey}_45" -> {
                    lastSpokenKey = "${baseKey}_45"
                    speak(nextStep.instruction)
                }
                distToTurn in 120.0..180.0 && lastSpokenKey != "${baseKey}_150" && lastSpokenKey != "${baseKey}_45" -> {
                    lastSpokenKey = "${baseKey}_150"
                    speak(localized("Dalam 150 meter, ${nextStep.instruction}", "前方 150 米，${nextStep.instruction}"))
                }
            }
        }

        // 2. Universal Watch Turn & Trail Notifications (100% Pure ASCII — zero '?' on GTR 1, Redmi Watch 3 Active, Mi Band)
        if (SavedPlacesManager.isGtr1NotifEnabled(this)) {
            val (dirIcon, dirWord) = when (nextStep.maneuver) {
                "turn-left" -> "<<<" to localized("BELOK KIRI", "左转")
                "turn-right" -> ">>>" to localized("BELOK KANAN", "右转")
                "sharp-left" -> "v<<" to localized("KIRI TAJAM", "向左急转")
                "sharp-right" -> ">>v" to localized("KANAN TAJAM", "向右急转")
                "slight-left" -> "<\\\\" to localized("SERONG KIRI", "向左前方行驶")
                "slight-right" -> "//>" to localized("SERONG KANAN", "向右前方行驶")
                "uturn" -> "[U]" to localized("PUTAR BALIK", "掉头")
                "roundabout" -> "(O)" to localized("BUNDARAN", "环岛")
                "arrive" -> "[FIN]" to localized("TIBA", "到达")
                else -> "^^^" to localized("LURUS", "直行")
            }
            val metaLine = buildString {
                append(formatDistance(remainingDist))
                if (arrivalStr.isNotBlank()) append(localized(" | Tiba ", " • 到达 ")).append(arrivalStr)
                if (elevInfo.hasElevation) {
                    if (isHeadingBackMode && elevInfo.descentAheadM > elevInfo.climbAheadM) {
                        append(localized("\nTurun -", "\n下降 -")).append(elevInfo.descentAheadM).append(" m")
                    } else if (elevInfo.climbAheadM > 0) {
                        append(localized("\nNanjak +", "\n爬升 +")).append(elevInfo.climbAheadM).append(" m")
                    }
                }
                if (nextWp != null) {
                    append(" | ").append(nextWp.name.take(14))
                        .append(" (").append(formatDistance(nextWp.distanceM.toDouble())).append(")")
                }
            }
            val bodyWithMeta = "${nextStep.instruction}\n$metaLine"

            when {
                nextStep.maneuver == "arrive" && distToTurn <= 35.0 && lastGtr1Key != "${baseKey}_arr" -> {
                    lastGtr1Key = "${baseKey}_arr"
                    sendGtr1Notification(localized("[FIN] TIBA DI TUJUAN", "[FIN] 已到达目的地"), localized("${activeDestLabel.ifBlank { "Anda telah tiba" }}\nNavigasi selesai", "${activeDestLabel.ifBlank { "已到达" }}\n导航结束"))
                }
                distToTurn <= 50.0 && lastGtr1Key != "${baseKey}_50" -> {
                    lastGtr1Key = "${baseKey}_50"
                    sendGtr1Notification("$dirIcon ${formatDistance(distToTurn)} | $dirWord", bodyWithMeta)
                }
                distToTurn > 50.0 && distToTurn <= 200.0 && lastGtr1Key != "${baseKey}_180" && lastGtr1Key != "${baseKey}_50" -> {
                    lastGtr1Key = "${baseKey}_180"
                    sendGtr1Notification(localized("$dirIcon ${formatDistance(distToTurn)} | SIAP $dirWord", "$dirIcon ${formatDistance(distToTurn)} • 准备$dirWord"), bodyWithMeta)
                }
                distToTurn > 200.0 && !lastGtr1Key.startsWith(baseKey) -> {
                    lastGtr1Key = "${baseKey}_init"
                    sendGtr1Notification("$dirIcon ${formatDistance(distToTurn)} | $dirWord", bodyWithMeta)
                }
            }

            // Dedicated Waypoint Approaching alert (Pos 1, Summit, SPBU, Rest Area)
            if (nextWp != null && nextWp.distanceM <= 80) {
                val wpKey = "wp_${nextWp.name}"
                if (lastGtr1Key != wpKey) {
                    lastGtr1Key = wpKey
                    val climbTxt = if (nextWp.climbM > 0) " | +${nextWp.climbM} m" else ""
                    sendGtr1Notification(
                        "[WP] ${nextWp.name} (${nextWp.distanceM} m)",
                        localized("Mendekati ${nextWp.name}$climbTxt\n${formatDistance(remainingDist)} | Tiba $arrivalStr", "即将到达 ${nextWp.name}$climbTxt\n${formatDistance(remainingDist)} • $arrivalStr 到达")
                    )
                }
            }
        }

        // 3. Auto-Finish 3D Trip Report upon arriving at destination (independent of GTR 1 toggle)
        if (nextStep.maneuver == "arrive" && distToTurn <= 35.0 && !hasShownArrivalReport && TripRecorder.isRecording) {
            val summary = TripRecorder.getSummary()
            if (summary.pointCount >= 3 && summary.distanceMeters >= 100.0) {
                hasShownArrivalReport = true
                finalizeTripAndOpenReportIfEligible(minDistMeters = 100.0, minPoints = 3)
            }
        }
    }

    private fun sanitizeAsciiForWatch(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch == '\n' || (ch.code in 32..126)) {
                sb.append(ch)
            }
        }
        return sb.toString().replace(Regex(" {2,}"), " ").trim()
    }

    private fun createGtr1NotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                GTR1_CHANNEL_ID,
                localized("Notifikasi Navigasi Universal (Redmi / Mi Band / GTR 1)", "通用导航通知（Redmi / 小米手环 / GTR 1）"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = localized("Notifikasi belokan, ETA, elevasi & waypoint untuk Redmi Watch, Mi Band, Amazfit GTR 1, dll", "向手表或手环发送转向、预计到达时间、海拔和途经点通知")
                enableVibration(true)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun sendGtr1Notification(title: String, body: String) {
        if (!SavedPlacesManager.isGtr1NotifEnabled(this)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            val cleanTitle = sanitizeAsciiForWatch(title)
            val cleanBody = sanitizeAsciiForWatch(body)
            val mgr = getSystemService(NotificationManager::class.java)
            val notif = NotificationCompat.Builder(this, GTR1_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle(cleanTitle)
                .setContentText(cleanBody.substringBefore("\n"))
                .setStyle(NotificationCompat.BigTextStyle().bigText(cleanBody))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setOnlyAlertOnce(false)
                .setAutoCancel(true)
                .build()
            mgr.notify(GTR1_NOTIF_ID, notif)
        } catch (_: Exception) {
        }
    }

    private fun speak(text: String) {
        if (!voiceEnabled || !ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nav_${System.currentTimeMillis()}")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val candidates = if (simplifiedChinese) listOf(Locale.SIMPLIFIED_CHINESE, Locale.getDefault()) else listOf(Locale("id", "ID"), Locale("in", "ID"), Locale.getDefault())
            for (loc in candidates) {
                val res = tts?.setLanguage(loc)
                if (res != null && res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                    ttsReady = true
                    return
                }
            }
            ttsReady = false
        }
    }

    // Only throttle routine bitmaps under thermal pressure. Commands, heading,
    // location tracking, voice and turn alerts keep their normal cadence.
    private fun watchMapInterval(): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 1000L
        val status = runCatching { powerManager?.currentThermalStatus }.getOrNull() ?: return 1000L
        return when {
            status >= android.os.PowerManager.THERMAL_STATUS_SEVERE -> 4000L
            status >= android.os.PowerManager.THERMAL_STATUS_MODERATE -> 2000L
            else -> 1000L
        }
    }

    private fun maybeRenderMapImage(
        userPos: GeoPoint,
        headingDeg: Double,
        routeGeom: List<GeoPoint>?,
        waypoints: List<RouteWaypoint>?,
        trailMode: Boolean,
        force: Boolean
    ) {
        watchMaps.offer(
            WatchMapPipeline.View(
                GeoPoint(userPos.latitude, userPos.longitude), headingDeg, routeGeom,
                waypoints, trailMode, watchZoom, darkMapMode, northUpLocked, is3DPerspectiveEnabled
            ),
            force
        )
    }

    private fun refreshStatusLabels() {
        val watchBadge = when {
            NavLocalServer.isWatchConnected() && HuaweiWearBridge.isConnected() -> "⌚ Amazfit + Huawei ✓"
            HuaweiWearBridge.isConnected() -> "⌚ ${HuaweiWearBridge.getDeviceName()} ✓"
            NavLocalServer.isWatchConnected() -> localized("⌚ Amazfit Terhubung ✓", "⌚ 已连接 Amazfit ✓")
            else -> localized("⌚ Menunggu Jam", "⌚ 等待手表连接")
        }
        val gpsBadge = if (hasLocationFix) localized("GPS Aktif", "GPS 已定位") else localized("Mencari GPS...", "正在定位…")
        val tileErr = NavMapRenderer.getLastFetchError()
        val tileHint = if (NavMapRenderer.getLoadedTileCount() == 0 && tileErr.isNotEmpty()) {
            localized(" • ⚠️ Peta: $tileErr", " • ⚠️ 地图：$tileErr")
        } else {
            localized(" • Tekan lama peta / cari", " • 长按地图或搜索")
        }
        tvIdleStatus.text = "$watchBadge • $gpsBadge$tileHint"
    }

    private fun showRecentSearches() {
        val prefs = getSharedPreferences("nav_recent", Context.MODE_PRIVATE)
        val raw = prefs.getString("items", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        suggestions.clear()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val pt = GeoPoint(o.getDouble("lat"), o.getDouble("lon"))
            suggestions.add(
                PlaceSuggestion(
                    name = o.getString("name"),
                    subtitle = localized("Riwayat • ", "历史记录 • ") + o.optString("sub", ""),
                    location = pt,
                    distanceMeters = if (hasLocationFix) currentLocation.distanceToAsDouble(pt) else null
                )
            )
        }
        suggestionAdapter.notifyDataSetChanged()
        lvSuggestions.visibility = if (suggestions.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun saveRecentPlace(item: PlaceSuggestion) {
        val prefs = getSharedPreferences("nav_recent", Context.MODE_PRIVATE)
        val raw = prefs.getString("items", "[]") ?: "[]"
        val old = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val updated = JSONArray()
        updated.put(JSONObject().apply {
            put("name", item.name)
            put("sub", item.subtitle.removePrefix(localized("Riwayat • ", "历史记录 • ")))
            put("lat", item.location.latitude)
            put("lon", item.location.longitude)
        })
        for (i in 0 until old.length()) {
            val o = old.getJSONObject(i)
            if (o.optString("name") != item.name && updated.length() < 6) {
                updated.put(o)
            }
        }
        prefs.edit().putString("items", updated.toString()).apply()
    }

    private fun requestPermissionsAndStart() {
        val needed = mutableListOf<String>()
        val fine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 1001)
        }
        if (fine || coarse) {
            startLocationUpdates()
            startNavServiceSafely(localized("Siap terhubung ke Amazfit Balance 2", "等待连接 Amazfit Balance 2"))
        }
    }

    private fun startNavServiceSafely(text: String) {
        try {
            NavForegroundService.start(this, text)
        } catch (_: Exception) {
            NavLocalServer.start()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}

        val providers = mutableListOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            providers.add(0, LocationManager.FUSED_PROVIDER)
        }

        var bestLast: Location? = null
        for (provider in providers) {
            try {
                if (locationManager.isProviderEnabled(provider)) {
                    locationManager.requestLocationUpdates(provider, 1000L, 2f, this)
                }
                val last = locationManager.getLastKnownLocation(provider)
                if (last != null && (bestLast == null || last.time > bestLast.time)) {
                    bestLast = last
                }
            } catch (_: Exception) {}
        }
        bestLast?.let { onLocationChanged(it) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            val granted = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                startLocationUpdates()
                startNavServiceSafely(localized("Siap terhubung ke Amazfit Balance 2", "等待连接 Amazfit Balance 2"))
            }
        }
    }

    private fun showGuideDialog() {
        AlertDialog.Builder(this)
            .setTitle(localized("Panduan Amazfit & Huawei Nav v3.1", "Amazfit 与华为手表导航指南"))
            .setMessage(
                if (simplifiedChinese) """
                1. 搜索目的地、长按地图选点，或选择家、公司或收藏。预览路线时点击 ☆ 可保存地点。
                2. 选择出行方式并比较路线。摩托车会避开收费路段。点击 🔊 可切换语音播报。
                3. 点“离线地图”下载沿途地图，或在设置中下载周边 3.5 公里地图。手机和手表共享缓存。
                4. 在设置中选择自动或手动限速。超速时会有语音和振动提醒。
                5. 在 Amazfit 手表上打开导航应用，地图和缩放会自动同步。
                6. 华为手表可在设置中启用 Wear Engine 全屏地图，或在华为运动健康中允许转向通知。
                7. 其他设备可启用通用通知，并在配套应用中允许 Amazfit 导航发送通知。
                """.trimIndent() else """
                1. Cari tujuan di kolom atas (saran otomatis), tekan lama titik di peta, atau pakai pintasan 1-tap 🏠 Rumah / 🏢 Kantor / ⭐ Favorit (tekan ☆ saat pratinjau rute untuk menyimpan).
                2. Pilih kendaraan: Mobil, Motor (otomatis hindari tol), Jalan Kaki, atau Bus, lalu bandingkan rute alternatif. Panduan suara Bahasa Indonesia (🔊/🔇) aktif otomatis.
                3. Peta Offline Bersama: tekan "📥 Offline" di pratinjau rute, atau buka ⚙️ Pengaturan untuk mengunduh area sekitar (3.5 km). Cache dipakai bersama oleh HP, Amazfit & Huawei Watch!
                4. Batas Kecepatan: atur di ⚙️ Pengaturan (Otomatis atau 40–100 km/j). Rambu batas muncul di HP & Jam, otomatis memberi peringatan suara & getar saat ngebut.
                5. Amazfit (28 Model Zepp OS 3.0+): buka app Amazfit Nav di jam — peta & zoom + / - langsung sinkron otomatis.
                6. Huawei Watch (Fit 5/4/3, GT 3–6, Watch 3–6): aktifkan di ⚙️ Pengaturan → Huawei Watch (Wear Engine) untuk peta full-screen, atau nyalakan Mode Notifikasi Belokan + izinkan di Huawei Health untuk langsung pakai.
                7. Mode Universal (Amazfit GTR 1 / GTR 2 / GTS 2e / jam lain): aktifkan Notifikasi Belokan di ⚙️ Pengaturan & izinkan "Amazfit Nav" di Zepp / Huawei Health.
                """.trimIndent()
            )
            .setPositiveButton(localized("Mengerti", "知道了"), null)
            .show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        currentFocus?.let { imm.hideSoftInputFromWindow(it.windowToken, 0) }
    }

    private fun formatDistance(meters: Double): String {
        return if (meters >= 1000.0) String.format(Locale.US, "%.1f km", meters / 1000.0)
        else "${meters.toInt()} m"
    }

    private fun formatDuration(seconds: Double): String {
        val mins = (seconds / 60.0).toInt().coerceAtLeast(1)
        return if (mins >= 60) localized("${mins / 60} j ${mins % 60} mnt", "${mins / 60}小时${mins % 60}分钟") else localized("$mins mnt", "${mins}分钟")
    }

    private fun formatArrivalClock(secondsFromNow: Double): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return fmt.format(Date(System.currentTimeMillis() + (secondsFromNow * 1000).toLong()))
    }

    private fun maneuverGlyph(m: String): String = when (m) {
        "turn-left" -> "↰"
        "turn-right" -> "↱"
        "sharp-left" -> "↙"
        "sharp-right" -> "↘"
        "slight-left" -> "↖"
        "slight-right" -> "↗"
        "uturn" -> "↶"
        "roundabout" -> "⟲"
        "arrive" -> "⚑"
        else -> "↑"
    }

    inner class SuggestionAdapter : BaseAdapter() {
        override fun getCount(): Int = suggestions.size
        override fun getItem(position: Int): PlaceSuggestion = suggestions[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = convertView ?: LayoutInflater.from(this@MainActivity)
                .inflate(R.layout.item_suggestion, parent, false)
            val item = suggestions[position]
            v.findViewById<TextView>(R.id.tvPlaceName).text = item.name
            v.findViewById<TextView>(R.id.tvPlaceSub).text = item.subtitle
            val distTv = v.findViewById<TextView>(R.id.tvPlaceDist)
            distTv.text = item.distanceMeters?.let { formatDistance(it) } ?: ""
            return v
        }
    }

    private fun setNorthUpLockedState(locked: Boolean, showToast: Boolean) {
        northUpLocked = locked
        SavedPlacesManager.setNorthUpLocked(this, locked)
        updateCompassLockUI()
        mapView.mapOrientation = if (locked) 0f else if (isNavigating) -(if (hasCompassHeading && currentSpeedMs < 1.5f) compassHeadingDeg else currentHeading).toFloat() else 0f
        if (isNavigating || isPhoneTilted3D) {
            applyPhone3DPerspective(is3DPerspectiveEnabled && !locked, animate = true)
        }
        mapView.invalidate()
        if (showToast) {
            Toast.makeText(
                this,
                if (locked) localized("🔒 Kunci Utara (North-Up): Peta stabil, panah berputar", "🔒 北向上：地图固定，箭头旋转") else localized("🧭 Kompas Aktif (Heading-Up): Peta ikut arah hadap", "🧭 朝向向上：地图随朝向旋转"),
                Toast.LENGTH_SHORT
            ).show()
        }
        pushPayload(active = isNavigating, forceMapRender = true)
    }

    private fun updateTilt3DButtonUI() {
        if (!::btnTilt3D.isInitialized) return
        if (is3DPerspectiveEnabled) {
            btnTilt3D.text = "3D"
            btnTilt3D.setTextColor(Color.parseColor("#FF8A65"))
        } else {
            btnTilt3D.text = "2D"
            btnTilt3D.setTextColor(Color.parseColor("#94A3B8"))
        }
    }

    private fun applyPhone3DPerspective(enable3D: Boolean, animate: Boolean = true) {
        if (!::mapView.isInitialized) return
        isPhoneTilted3D = enable3D
        val density = resources.displayMetrics.density
        mapView.cameraDistance = 9500f * density
        val w = mapView.width.toFloat().coerceAtLeast(1f)
        val h = mapView.height.toFloat().coerceAtLeast(1f)
        mapView.pivotX = w * 0.5f
        mapView.pivotY = h * 0.72f

        val targetRotX = if (enable3D) 44f else 0f
        val targetScaleX = if (enable3D) 1.32f else 1.0f
        val targetScaleY = if (enable3D) 1.44f else 1.0f
        val targetTransY = if (enable3D) -h * 0.05f else 0f

        if (animate) {
            mapView.animate()
                .rotationX(targetRotX)
                .scaleX(targetScaleX)
                .scaleY(targetScaleY)
                .translationY(targetTransY)
                .setDuration(320L)
                .start()
        } else {
            mapView.rotationX = targetRotX
            mapView.scaleX = targetScaleX
            mapView.scaleY = targetScaleY
            mapView.translationY = targetTransY
        }
        if (::view3DHorizonScrim.isInitialized) {
            view3DHorizonScrim.visibility = if (enable3D) View.VISIBLE else View.GONE
        }
    }

    private fun updateCompassLockUI() {
        if (!::btnCompassLock.isInitialized) return
        if (northUpLocked) {
            btnCompassLock.text = "🔒N"
            btnCompassLock.setTextColor(Color.parseColor("#FFD60A"))
        } else {
            btnCompassLock.text = "🧭"
            btnCompassLock.setTextColor(Color.parseColor("#00E5FF"))
        }
    }

    private fun registerCompassSensors() {
        val mgr = sensorManager ?: return
        val rot = mgr.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rot != null) {
            mgr.registerListener(this, rot, SensorManager.SENSOR_DELAY_UI)
        } else {
            val acc = mgr.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val mag = mgr.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            if (acc != null && mag != null) {
                mgr.registerListener(this, acc, SensorManager.SENSOR_DELAY_UI)
                mgr.registerListener(this, mag, SensorManager.SENSOR_DELAY_UI)
            }
        }
    }

    private fun unregisterCompassSensors() {
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Exception) {
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        var rawAzimuthDeg: Double? = null
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                SensorManager.getOrientation(rotMatrix, orientAngles)
                rawAzimuthDeg = (Math.toDegrees(orientAngles[0].toDouble()) + 360.0) % 360.0
            }
            Sensor.TYPE_ACCELEROMETER -> {
                gravityVals = event.values.clone()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                geomagVals = event.values.clone()
                val g = gravityVals
                val m = geomagVals
                if (g != null && m != null && SensorManager.getRotationMatrix(rotMatrix, null, g, m)) {
                    SensorManager.getOrientation(rotMatrix, orientAngles)
                    rawAzimuthDeg = (Math.toDegrees(orientAngles[0].toDouble()) + 360.0) % 360.0
                }
            }
        }

        val az = rawAzimuthDeg ?: return
        if (!hasCompassHeading) {
            compassHeadingDeg = az
            hasCompassHeading = true
        } else {
            // Smooth circular low-pass filter so compass never jitters
            var delta = (az - compassHeadingDeg + 540.0) % 360.0 - 180.0
            compassHeadingDeg = (compassHeadingDeg + delta * 0.18 + 360.0) % 360.0
        }

        if (phoneVisible) updatePhoneOrientation()

        val now = System.currentTimeMillis()
        if (isNavigating && currentSpeedMs < 1.5f && (now - lastCompassPushMs) >= 1200L) {
            lastCompassPushMs = now
            pushPayload(active = true, forceMapRender = false)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun updatePhoneOrientation() {
        if (isNavigating && !northUpLocked && currentSpeedMs < 1.5f && hasCompassHeading) {
            mapView.mapOrientation = -compassHeadingDeg.toFloat()
        } else if (northUpLocked && mapView.mapOrientation != 0f) {
            mapView.mapOrientation = 0f
        }
    }

    override fun onStart() {
        super.onStart()
        phoneVisible = true
        watchMaps.resumeIfNeeded()
        uiHandler.post(statusTicker)
        userMarker?.position = currentLocation
        if (mapNeedsCenter) {
            mapView.controller.setCenter(currentLocation)
            if (!isNavigating && previewDest == null) mapView.controller.setZoom(16.5)
            mapNeedsCenter = false
        }
        updatePhoneOrientation()
        pendingNavUi?.invoke()
        pendingNavUi = null
    }

    override fun onStop() {
        phoneVisible = false
        uiHandler.removeCallbacks(statusTicker)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        registerCompassSensors()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        if (!isNavigating) {
            unregisterCompassSensors()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterCompassSensors()
        watchMaps.close()
        uiHandler.removeCallbacks(statusTicker)
        tts?.stop()
        tts?.shutdown()
        if (::locationManager.isInitialized) {
            locationManager.removeUpdates(this)
        }
        if (!isNavigating) {
            NavForegroundService.stop(this)
            NavLocalServer.stop()
            HuaweiWearBridge.release()
        }
    }
}
