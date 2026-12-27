package com.kkats.bharatroads

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kkats.bharatroads.data.BharatDatabase
import com.kkats.bharatroads.data.BharatLanguages
import com.kkats.bharatroads.data.IndianLanguage
import com.kkats.bharatroads.data.IndianPlace
import com.kkats.bharatroads.data.MapPackInfo
import com.kkats.bharatroads.data.PackManager
import com.kkats.bharatroads.data.SavedSpot
import com.kkats.bharatroads.engine.AiMessage
import com.kkats.bharatroads.engine.BharatAiRouter
import com.kkats.bharatroads.engine.RoutePlan
import com.kkats.bharatroads.engine.VehicleProfile
import com.kkats.bharatroads.map.BharatMapMode
import com.kkats.bharatroads.map.MapStyleBuilder
import com.kkats.bharatroads.service.BharatChannels
import com.kkats.bharatroads.service.BharatNavigationService
import com.kkats.bharatroads.service.SupportUpiHelper
import com.kkats.bharatroads.ui.AdaptiveGlassSurface
import com.kkats.bharatroads.ui.BharatPalette
import com.kkats.bharatroads.ui.DeviceCapability
import com.kkats.bharatroads.ui.SurfaceMode
import com.kkats.bharatroads.ui.bharatPalette
import com.kkats.bharatroads.ui.bharatRadioColors
import com.kkats.bharatroads.ui.bharatSwitchColors
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import java.util.Locale
import kotlin.math.roundToInt

private const val PREFS_NAME = "bharat_roads_prefs"
private const val SRC_ROUTE = "bharat-route-src"
private const val LYR_ROUTE_GLOW = "bharat-route-glow"
private const val LYR_ROUTE_CORE = "bharat-route-core"
private const val SRC_USER = "bharat-user-src"
private const val LYR_USER_HALO = "bharat-user-halo"
private const val LYR_USER_DOT = "bharat-user-dot"
private const val SRC_PINS = "bharat-pins-src"
private const val LYR_PINS = "bharat-pins-layer"
private const val SRC_DROPPED = "bharat-dropped-src"
private const val LYR_DROPPED = "bharat-dropped-layer"

enum class BottomTab { MAP, AI, SETTINGS }

data class DroppedPin(val label: String, val lat: Double, val lng: Double)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var activeLocale: Locale = Locale.forLanguageTag("en-IN")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(applicationContext)
        BharatChannels.ensureCreated(applicationContext)
        tts = TextToSpeech(this, this)

        setContent {
            BharatRoadsApp(
                onSyncSystemBars = { isDark ->
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                        navigationBarStyle = if (isDark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    )
                },
                onLanguageChanged = { lang ->
                    activeLocale = lang.toLocale()
                    if (ttsReady) {
                        val res = tts?.setLanguage(activeLocale)
                        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts?.setLanguage(Locale.forLanguageTag("en-IN"))
                        }
                    }
                },
                onSpeak = { text, enabled ->
                    if (enabled && ttsReady) {
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bharat_nav")
                    }
                },
                onOpenVoiceInstaller = {
                    runCatching {
                        startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                    }
                }
            )
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = activeLocale
            ttsReady = true
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@SuppressLint("MissingPermission")
@Composable
fun BharatRoadsApp(
    onSyncSystemBars: (Boolean) -> Unit,
    onLanguageChanged: (IndianLanguage) -> Unit,
    onSpeak: (String, Boolean) -> Unit,
    onOpenVoiceInstaller: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val db = remember { BharatDatabase(context) }
    val aiRouter = remember { BharatAiRouter(db) }
    val packManager = remember { PackManager(context) }
    val deviceTier = remember { DeviceCapability.detectTier(context) }

    // Persisted Preferences
    var isDark by remember { mutableStateOf(prefs.getBoolean("is_dark", false)) }
    var mapMode by remember {
        mutableStateOf(
            runCatching { BharatMapMode.valueOf(prefs.getString("map_mode", if (isDark) BharatMapMode.TWILIGHT_NIGHT.name else BharatMapMode.STANDARD_DAY.name)!!) }
                .getOrDefault(if (isDark) BharatMapMode.TWILIGHT_NIGHT else BharatMapMode.STANDARD_DAY)
        )
    }
    var surfaceMode by remember {
        mutableStateOf(
            runCatching { SurfaceMode.valueOf(prefs.getString("surface_mode", SurfaceMode.AUTO.name)!!) }
                .getOrDefault(SurfaceMode.AUTO)
        )
    }
    var defaultVehicle by remember {
        mutableStateOf(
            runCatching { VehicleProfile.valueOf(prefs.getString("vehicle", VehicleProfile.CAR.name)!!) }
                .getOrDefault(VehicleProfile.CAR)
        )
    }
    var avoidTolls by remember { mutableStateOf(prefs.getBoolean("avoid_tolls", false)) }
    var voiceEnabled by remember { mutableStateOf(prefs.getBoolean("voice_enabled", true)) }
    var bilingualEnabled by remember { mutableStateOf(prefs.getBoolean("bilingual_labels", true)) }
    var selectedLang by remember { mutableStateOf(BharatLanguages.findByCode(prefs.getString("lang_code", "ta"))) }

    LaunchedEffect(isDark) {
        prefs.edit().putBoolean("is_dark", isDark).apply()
        onSyncSystemBars(isDark)
    }
    LaunchedEffect(mapMode) {
        prefs.edit().putString("map_mode", mapMode.name).apply()
    }
    LaunchedEffect(selectedLang) {
        prefs.edit().putString("lang_code", selectedLang.code).apply()
        onLanguageChanged(selectedLang)
    }

    val glassActive = DeviceCapability.isGlassActive(surfaceMode, deviceTier)
    val palette = remember(isDark, glassActive) { bharatPalette(isDark, glassActive) }
    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    // App State
    var activeTab by remember { mutableStateOf(BottomTab.MAP) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<IndianPlace>>(emptyList()) }
    var activeCategoryTitle by remember { mutableStateOf<String?>(null) }
    var activeRoute by remember { mutableStateOf<RoutePlan?>(null) }
    var isCalculatingRoute by remember { mutableStateOf(false) }
    var isNavigating by remember { mutableStateOf(false) }
    var droppedPin by remember { mutableStateOf<DroppedPin?>(null) }
    var showLayersDialog by remember { mutableStateOf(false) }
    var showSavedDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var savedSpots by remember { mutableStateOf(db.getAllSavedSpots()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // Offline Pack State
    var offlinePackPath by remember { mutableStateOf(packManager.activeOfflinePmTilesPath()) }
    var offlineTarPath by remember { mutableStateOf(packManager.activeOfflineValhallaTarPath()) }
    var offlinePlacesReady by remember { mutableStateOf(packManager.isFullPlacesDbReady()) }
    var downloadingPackId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableIntStateOf(0) }

    // Live GPS State
    var userLat by remember { mutableStateOf<Double?>(null) }
    var userLng by remember { mutableStateOf<Double?>(null) }
    var speedKmh by remember { mutableIntStateOf(0) }
    var hasLocationPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }

    var mapLibreRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReadyToken by remember { mutableIntStateOf(0) }

    // Bharat AI Messages
    var aiInput by remember { mutableStateOf("") }
    val aiMessages = remember {
        mutableStateListOf(
            AiMessage(
                id = 1L,
                isUser = false,
                text = "Bharat AI is ready offline. Ask any route in India, e.g. \"Salem to Erode\" or \"Kurumbalur to Visuvakudi Dam\"."
            )
        )
    }

    // Listen for "Stop" action clicked directly inside Android Navigation Notification
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == BharatChannels.ACTION_STOP_NAV) {
                    isNavigating = false
                    statusBanner = "Navigation stopped"
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(BharatChannels.ACTION_STOP_NAV),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // Permission Launchers
    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasLocationPerm = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotifPerm = granted }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun focusRouteOnMap(route: RoutePlan) {
        val map = mapLibreRef ?: return
        val bounds = LatLngBounds.Builder()
            .include(LatLng(route.originLat, route.originLng))
            .include(LatLng(route.destLat, route.destLng))
            .build()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 110, 270, 110, 330), 750)
    }

    fun calculateAndShowRoute(
        originName: String, originLat: Double, originLng: Double,
        destName: String, destLat: Double, destLng: Double,
        vehicle: VehicleProfile = defaultVehicle,
        noTolls: Boolean = avoidTolls,
        autoFocus: Boolean = true
    ) {
        scope.launch {
            isCalculatingRoute = true
            droppedPin = null
            val route = aiRouter.computeRoadRoute(
                originName, originLat, originLng,
                destName, destLat, destLng,
                vehicle, noTolls,
                valhallaTarPath = offlineTarPath,
                cacheDir = context.cacheDir
            )
            activeRoute = route
            isCalculatingRoute = false
            if (autoFocus) focusRouteOnMap(route)
            if (isNavigating) {
                BharatNavigationService.update(
                    context, route.destName, route.formattedDuration(), route.formattedDistance(), route.firstInstruction()
                )
            }
        }
    }

    // Voice Speech Recognizer Launcher
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                scope.launch {
                    aiMessages.add(AiMessage(System.nanoTime(), true, spoken))
                    isCalculatingRoute = true
                    val (reply, route) = aiRouter.parseAndComputeRoad(
                        spoken, userLat, userLng, defaultVehicle, avoidTolls, offlineTarPath, context.cacheDir
                    )
                    isCalculatingRoute = false
                    aiMessages.add(AiMessage(System.nanoTime() + 1, false, reply, route))
                    if (route != null) {
                        activeRoute = route
                        onSpeak(reply, voiceEnabled)
                        activeTab = BottomTab.MAP
                        focusRouteOnMap(route)
                    } else {
                        activeTab = BottomTab.AI
                    }
                }
            }
        }
    }

    fun launchVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLang.ttsTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a route, e.g. Salem to Erode")
        }
        runCatching { voiceLauncher.launch(intent) }.onFailure {
            statusBanner = "Voice input unavailable \u2014 type in Bharat AI instead."
        }
    }

    // Live GPS Listener + Navigation Notification Sync
    DisposableEffect(hasLocationPerm) {
        if (!hasLocationPerm) return@DisposableEffect onDispose {}
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                userLat = location.latitude
                userLng = location.longitude
                speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).roundToInt() else 0
                if (isNavigating) {
                    mapLibreRef?.animateCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder()
                                .target(LatLng(location.latitude, location.longitude))
                                .zoom(15.5)
                                .bearing(if (location.hasBearing()) location.bearing.toDouble() else 0.0)
                                .tilt(45.0)
                                .build()
                        ),
                        500
                    )
                    activeRoute?.let { r ->
                        val remKm = aiRouter.haversineKm(location.latitude, location.longitude, r.destLat, r.destLng) * 1.18
                        val remMin = ((remKm / r.vehicle.avgRegionalKmh) * 60.0).roundToInt().coerceAtLeast(1)
                        val remDistStr = if (remKm >= 100.0) "${remKm.roundToInt()} km" else String.format("%.1f km", remKm)
                        val remEtaStr = if (remMin >= 60) "${remMin / 60} h ${remMin % 60} min" else "$remMin min"
                        BharatNavigationService.update(context, r.destName, remEtaStr, remDistStr, r.firstInstruction())
                    }
                }
            }
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
            @Deprecated("Deprecated in Android API")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }

        val last = runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }.getOrNull()
        if (last != null) {
            userLat = last.latitude
            userLng = last.longitude
        }

        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 4f, listener) }
        runCatching { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 15f, listener) }
        onDispose { runCatching { lm.removeUpdates(listener) } }
    }

    // Sync Route + GPS + Dropped Pin Layers
    fun updateMapOverlays(style: Style) {
        val route = activeRoute
        val routeGeoJson = route?.toGeoJsonLine() ?: """{"type":"FeatureCollection","features":[]}"""
        val pinsGeoJson = if (route != null) {
            """{"type":"FeatureCollection","features":[
                {"type":"Feature","geometry":{"type":"Point","coordinates":[${route.originLng},${route.originLat}]}},
                {"type":"Feature","geometry":{"type":"Point","coordinates":[${route.destLng},${route.destLat}]}}
            ]}"""
        } else """{"type":"FeatureCollection","features":[]}"""

        val userGeoJson = if (userLat != null && userLng != null) {
            """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[$userLng,$userLat]}}]}"""
        } else """{"type":"FeatureCollection","features":[]}"""

        val drop = droppedPin
        val dropGeoJson = if (drop != null) {
            """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[${drop.lng},${drop.lat}]}}]}"""
        } else """{"type":"FeatureCollection","features":[]}"""

        style.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(routeGeoJson)
        style.getSourceAs<GeoJsonSource>(SRC_PINS)?.setGeoJson(pinsGeoJson)
        style.getSourceAs<GeoJsonSource>(SRC_USER)?.setGeoJson(userGeoJson)
        style.getSourceAs<GeoJsonSource>(SRC_DROPPED)?.setGeoJson(dropGeoJson)
    }

    // Reload MapLibre Style on Layer / Theme / Language / Offline Pack Change
    LaunchedEffect(mapLibreRef, isDark, mapMode, offlinePackPath, bilingualEnabled, selectedLang) {
        val map = mapLibreRef ?: return@LaunchedEffect
        val styleJson = MapStyleBuilder.buildStyleJson(
            isDark = isDark,
            highwayFocus = mapMode == BharatMapMode.HIGHWAY_FOCUS,
            offlinePmTilesPath = offlinePackPath,
            mapMode = mapMode,
            bilingualEnabled = bilingualEnabled,
            localOsmKey = selectedLang.osmKey
        )
        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
            if (style.getSource(SRC_ROUTE) == null) {
                style.addSource(GeoJsonSource(SRC_ROUTE, """{"type":"FeatureCollection","features":[]}"""))
                style.addLayer(
                    LineLayer(LYR_ROUTE_GLOW, SRC_ROUTE).withProperties(
                        PropertyFactory.lineColor(AndroidColor.parseColor("#1D4ED8")),
                        PropertyFactory.lineWidth(12f),
                        PropertyFactory.lineOpacity(0.35f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )
                style.addLayer(
                    LineLayer(LYR_ROUTE_CORE, SRC_ROUTE).withProperties(
                        PropertyFactory.lineColor(AndroidColor.parseColor("#3B82F6")),
                        PropertyFactory.lineWidth(5.5f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )
            }
            if (style.getSource(SRC_PINS) == null) {
                style.addSource(GeoJsonSource(SRC_PINS, """{"type":"FeatureCollection","features":[]}"""))
                style.addLayer(
                    CircleLayer(LYR_PINS, SRC_PINS).withProperties(
                        PropertyFactory.circleColor(AndroidColor.WHITE),
                        PropertyFactory.circleRadius(6.5f),
                        PropertyFactory.circleStrokeColor(AndroidColor.parseColor("#1D4ED8")),
                        PropertyFactory.circleStrokeWidth(3f)
                    )
                )
            }
            if (style.getSource(SRC_DROPPED) == null) {
                style.addSource(GeoJsonSource(SRC_DROPPED, """{"type":"FeatureCollection","features":[]}"""))
                style.addLayer(
                    CircleLayer(LYR_DROPPED, SRC_DROPPED).withProperties(
                        PropertyFactory.circleColor(AndroidColor.parseColor("#EA580C")),
                        PropertyFactory.circleRadius(8f),
                        PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
                        PropertyFactory.circleStrokeWidth(2.8f)
                    )
                )
            }
            if (style.getSource(SRC_USER) == null) {
                style.addSource(GeoJsonSource(SRC_USER, """{"type":"FeatureCollection","features":[]}"""))
                style.addLayer(
                    CircleLayer(LYR_USER_HALO, SRC_USER).withProperties(
                        PropertyFactory.circleColor(AndroidColor.parseColor("#3B82F6")),
                        PropertyFactory.circleRadius(15f),
                        PropertyFactory.circleOpacity(0.28f)
                    )
                )
                style.addLayer(
                    CircleLayer(LYR_USER_DOT, SRC_USER).withProperties(
                        PropertyFactory.circleColor(AndroidColor.parseColor("#2563EB")),
                        PropertyFactory.circleRadius(6.5f),
                        PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
                        PropertyFactory.circleStrokeWidth(2.5f)
                    )
                )
            }
            updateMapOverlays(style)
            styleReadyToken++
        }
    }

    LaunchedEffect(activeRoute, userLat, userLng, droppedPin, styleReadyToken) {
        val style = mapLibreRef?.style ?: return@LaunchedEffect
        if (style.isFullyLoaded) updateMapOverlays(style)
    }

    fun selectPlaceForRoute(place: IndianPlace) {
        val startLat = userLat ?: 11.2465
        val startLng = userLng ?: 78.8072
        val startName = if (userLat != null) "Your Location" else "Kurumbalur"
        searchQuery = place.name
        searchResults = emptyList()
        activeCategoryTitle = null
        keyboard?.hide()
        calculateAndShowRoute(startName, startLat, startLng, place.name, place.lat, place.lng)
    }

    fun handleQuickSpot(slot: String, labelFallback: String) {
        val existing = db.getSpot(slot)
        if (existing != null) {
            val startLat = userLat ?: 11.2465
            val startLng = userLng ?: 78.8072
            calculateAndShowRoute(
                if (userLat != null) "Your Location" else "Kurumbalur",
                startLat, startLng,
                existing.label, existing.lat, existing.lng
            )
        } else {
            val saveLat = userLat ?: 11.2465
            val saveLng = userLng ?: 78.8072
            val sub = if (userLat != null) "Saved from GPS" else "Kurumbalur, Tamil Nadu"
            db.saveSpot(SavedSpot(slot, labelFallback, sub, saveLat, saveLng))
            savedSpots = db.getAllSavedSpots()
            statusBanner = "$labelFallback saved. Tap again anytime to navigate."
        }
    }

    fun triggerCategoryDiscovery(label: String, keyword: String) {
        val center = mapLibreRef?.cameraPosition?.target
        val cLat = userLat ?: center?.latitude ?: 11.2465
        val cLng = userLng ?: center?.longitude ?: 78.8072
        val hits = db.searchNearbyByCategory(keyword, cLat, cLng, radiusKm = 45.0, limit = 8)
        if (hits.isNotEmpty()) {
            activeCategoryTitle = "Nearby $label"
            searchResults = hits
        } else {
            statusBanner = "Download the Tamil Nadu Offline Bundle in Settings to browse nearby $label."
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBase)
    ) {
        // 1. Full-Bleed MapLibre 60fps Canvas
        BharatMapCanvas(
            onMapReady = { map ->
                mapLibreRef = map
                map.uiSettings.isCompassEnabled = false
                map.uiSettings.isLogoEnabled = false
                map.uiSettings.isAttributionEnabled = false
                map.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(11.2465, 78.8072))
                    .zoom(7.5)
                    .build()

                map.addOnMapLongClickListener { point ->
                    droppedPin = DroppedPin(
                        label = "Pinned Location",
                        lat = point.latitude,
                        lng = point.longitude
                    )
                    searchResults = emptyList()
                    activeCategoryTitle = null
                    true
                }
                map.addOnMapClickListener {
                    if (searchResults.isNotEmpty()) {
                        searchResults = emptyList()
                        activeCategoryTitle = null
                    }
                    false
                }
            }
        )

        // 2. Active Tab Overlays
        when (activeTab) {
            BottomTab.MAP -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isNavigating && activeRoute != null) {
                        // Turn-by-Turn Active Navigation Top HUD
                        val r = activeRoute!!
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(Brush.horizontalGradient(listOf(Color(0xFF1D4ED8), Color(0xFF2563EB))))
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.TurnRight, null, tint = Color.White, modifier = Modifier.size(26.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = r.firstInstruction(),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "To ${r.destName} \u2022 ${r.highwayName}",
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        // Top Search Pill
                        AdaptiveGlassSurface(
                            palette = palette,
                            shape = RoundedCornerShape(28.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Search, "Search", tint = palette.textSecondary, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchQuery.isEmpty()) {
                                        Text(selectedLang.searchPlaceholder, color = palette.textMuted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { q ->
                                            searchQuery = q
                                            activeCategoryTitle = null
                                            searchResults = if (q.length >= 2) db.searchPlaces(q, 10) else emptyList()
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                                        cursorBrush = SolidColor(palette.accentBlue),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = {
                                            db.searchPlaces(searchQuery, 5).firstOrNull()?.let { selectPlaceForRoute(it) }
                                        }),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = ""; searchResults = emptyList(); activeCategoryTitle = null },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, "Clear", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { launchVoiceInput() }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Mic, "Voice Search", tint = palette.textPrimary, modifier = Modifier.size(22.dp))
                                }
                            }
                        }

                        Spacer(Modifier.height(9.dp))

                        // Google-Style Scrollable Discovery Strip
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp)
                        ) {
                            item {
                                DiscoveryChip(palette, Icons.Rounded.AutoAwesome, "Ask AI", palette.accentBlue) {
                                    activeTab = BottomTab.AI
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.Home, "Home", palette.accentGlow) {
                                    handleQuickSpot("HOME", "Home")
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.Work, "Work", palette.textSecondary) {
                                    handleQuickSpot("WORK", "Work")
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.LocalGasStation, "Petrol", Color(0xFFEA580C)) {
                                    triggerCategoryDiscovery("Petrol Bunks", "petrol")
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.LocalHospital, "Hospitals", Color(0xFFDC2626)) {
                                    triggerCategoryDiscovery("Hospitals", "hospital")
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.Restaurant, "Restaurants", Color(0xFFD97706)) {
                                    triggerCategoryDiscovery("Restaurants", "restaurant")
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.AccountBalance, "Temples", Color(0xFF7C3AED)) {
                                    triggerCategoryDiscovery("Temples", "temple")
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.WaterDrop, "Dams", Color(0xFF0284C7)) {
                                    triggerCategoryDiscovery("Dams", "dam")
                                }
                            }
                            item {
                                DiscoveryChip(palette, Icons.Rounded.Star, "Saved", palette.saffron) {
                                    savedSpots = db.getAllSavedSpots()
                                    showSavedDialog = true
                                }
                            }
                        }
                    }

                    // Compact Map Mode Status Badge
                    if (!isNavigating && searchResults.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            val badgeText = when {
                                mapMode == BharatMapMode.SATELLITE_HYBRID -> "Satellite Hybrid"
                                offlinePackPath != null -> "Offline \u2022 Tamil Nadu"
                                else -> "Online Vector Map"
                            }
                            AdaptiveGlassSurface(
                                palette = palette,
                                shape = RoundedCornerShape(14.dp),
                                elevation = 4.dp,
                                modifier = Modifier.clickable { showLayersDialog = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(if (offlinePackPath != null && mapMode != BharatMapMode.SATELLITE_HYBRID) palette.indiaGreen else palette.accentBlue)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(badgeText, color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }

                    // Search / Nearby Category Dropdown Results
                    AnimatedVisibility(visible = searchResults.isNotEmpty()) {
                        AdaptiveGlassSurface(
                            palette = palette,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                activeCategoryTitle?.let { title ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(title, color = palette.accentBlue, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text(
                                            "Close",
                                            color = palette.textMuted,
                                            fontSize = 12.sp,
                                            modifier = Modifier.clickable { searchResults = emptyList(); activeCategoryTitle = null }
                                        )
                                    }
                                }
                                searchResults.take(6).forEach { place ->
                                    val distKm = aiRouter.haversineKm(userLat ?: 11.2465, userLng ?: 78.8072, place.lat, place.lng)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectPlaceForRoute(place) }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.LocationOn, null, tint = palette.accentBlue, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(11.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            val displayName = if (bilingualEnabled && place.localName.isNotBlank()) "${place.name} (${place.localName})" else place.name
                                            Text(displayName, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${place.subtitle} \u2022 ${place.category}", color = palette.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(
                                            if (distKm >= 100) "${distKm.roundToInt()} km" else String.format("%.1f km", distKm),
                                            color = palette.accentGlow,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Route Calculating Indicator / Status Banner
                    AnimatedVisibility(visible = isCalculatingRoute || statusBanner != null) {
                        AdaptiveGlassSurface(
                            palette = palette,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .clickable { statusBanner = null }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCalculatingRoute) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = palette.accentBlue
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Calculating road route...", color = palette.textPrimary, fontSize = 12.sp)
                                } else {
                                    Text(statusBanner ?: "", color = palette.textPrimary, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                // Right Floating Vertical Stack: Day/Night, Compass, Map Layers, Locate Me
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp, top = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MapSideFab(
                        palette = palette,
                        icon = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        tint = if (isDark) Color(0xFFFBBF24) else Color(0xFF1D4ED8),
                        contentDesc = "Toggle Day/Night",
                        onClick = {
                            isDark = !isDark
                            if (mapMode == BharatMapMode.STANDARD_DAY || mapMode == BharatMapMode.TWILIGHT_NIGHT) {
                                mapMode = if (isDark) BharatMapMode.TWILIGHT_NIGHT else BharatMapMode.STANDARD_DAY
                            }
                        }
                    )
                    MapSideFab(
                        palette = palette,
                        icon = Icons.Rounded.Explore,
                        tint = Color(0xFFEF4444),
                        contentDesc = "Reset Compass North",
                        onClick = {
                            mapLibreRef?.let { m ->
                                m.animateCamera(
                                    CameraUpdateFactory.newCameraPosition(
                                        CameraPosition.Builder(m.cameraPosition).bearing(0.0).tilt(0.0).build()
                                    ),
                                    450
                                )
                            }
                        }
                    )
                    MapSideFab(
                        palette = palette,
                        icon = Icons.Rounded.Layers,
                        tint = if (mapMode == BharatMapMode.SATELLITE_HYBRID) palette.accentBlue else palette.textPrimary,
                        contentDesc = "Map Layers",
                        onClick = { showLayersDialog = true }
                    )
                    MapSideFab(
                        palette = palette,
                        icon = Icons.Rounded.MyLocation,
                        tint = palette.accentBlue,
                        contentDesc = "Locate Me",
                        onClick = {
                            if (!hasLocationPerm) {
                                locPermLauncher.launch(
                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                )
                            } else {
                                val lat = userLat ?: 11.2465
                                val lng = userLng ?: 78.8072
                                mapLibreRef?.animateCamera(
                                    CameraUpdateFactory.newCameraPosition(
                                        CameraPosition.Builder().target(LatLng(lat, lng)).zoom(15.0).build()
                                    ),
                                    700
                                )
                            }
                        }
                    )
                }

                // Speedometer Pill (Only when actively navigating)
                if (isNavigating) {
                    AdaptiveGlassSurface(
                        palette = palette,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, bottom = 192.dp)
                            .size(62.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("$speedKmh", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                            Text("km/h", color = palette.textMuted, fontSize = 10.sp)
                        }
                    }
                }

                // Dropped Pin Card (Long-Press Anywhere on Map)
                val pin = droppedPin
                if (pin != null && activeRoute == null) {
                    val dist = aiRouter.haversineKm(userLat ?: 11.2465, userLng ?: 78.8072, pin.lat, pin.lng)
                    AdaptiveGlassSurface(
                        palette = palette,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
                            .fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PinDrop, null, tint = palette.saffron, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pin.label, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text(
                                        String.format("%.5f, %.5f \u2022 %.1f km away", pin.lat, pin.lng, dist),
                                        color = palette.textMuted,
                                        fontSize = 12.sp
                                    )
                                }
                                IconButton(onClick = { droppedPin = null }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Close, "Dismiss", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        calculateAndShowRoute(
                                            if (userLat != null) "Your Location" else "Kurumbalur",
                                            userLat ?: 11.2465, userLng ?: 78.8072,
                                            "Pinned Location", pin.lat, pin.lng
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentBlue),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Directions", color = Color.White, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val key = "PIN_${System.currentTimeMillis() % 10000}"
                                        db.saveSpot(SavedSpot(key, "Pinned Spot", String.format("%.4f, %.4f", pin.lat, pin.lng), pin.lat, pin.lng))
                                        savedSpots = db.getAllSavedSpots()
                                        statusBanner = "Location saved to bookmarks."
                                    },
                                    border = BorderStroke(1.dp, palette.accentBlue.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Save", color = palette.textPrimary)
                                }
                            }
                        }
                    }
                }

                // Floating Route Summary ETA Card
                val currentRoute = activeRoute
                if (currentRoute != null) {
                    AdaptiveGlassSurface(
                        palette = palette,
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.chipFill)
                                    .clickable {
                                        val nextVehicle = when (currentRoute.vehicle) {
                                            VehicleProfile.CAR -> VehicleProfile.BIKE
                                            VehicleProfile.BIKE -> VehicleProfile.HEAVY
                                            VehicleProfile.HEAVY -> VehicleProfile.CAR
                                        }
                                        defaultVehicle = nextVehicle
                                        calculateAndShowRoute(
                                            currentRoute.originName, currentRoute.originLat, currentRoute.originLng,
                                            currentRoute.destName, currentRoute.destLat, currentRoute.destLng,
                                            nextVehicle, currentRoute.avoidTolls, autoFocus = false
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (currentRoute.vehicle) {
                                        VehicleProfile.CAR -> Icons.Rounded.DirectionsCar
                                        VehicleProfile.BIKE -> Icons.Rounded.TwoWheeler
                                        VehicleProfile.HEAVY -> Icons.Rounded.LocalShipping
                                    },
                                    contentDescription = currentRoute.vehicle.label,
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentRoute.formattedDuration(),
                                    color = palette.textPrimary,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${currentRoute.formattedDistance()} \u2022 ${currentRoute.highwayName}",
                                    color = palette.textSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${currentRoute.originName} \u2192 ${currentRoute.destName}",
                                    color = palette.textMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            IconButton(
                                onClick = {
                                    isNavigating = false
                                    BharatNavigationService.stop(context)
                                    activeRoute = null
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Close Route", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                            }

                            Spacer(Modifier.width(4.dp))

                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isNavigating) Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFDC2626)))
                                        else Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8)))
                                    )
                                    .clickable {
                                        if (!isNavigating) {
                                            ensureNotificationPermission()
                                            if (!hasLocationPerm) {
                                                locPermLauncher.launch(
                                                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                                                )
                                            }
                                            isNavigating = true
                                            BharatNavigationService.update(
                                                context,
                                                currentRoute.destName,
                                                currentRoute.formattedDuration(),
                                                currentRoute.formattedDistance(),
                                                currentRoute.firstInstruction()
                                            )
                                            onSpeak(
                                                "Starting navigation to ${currentRoute.destName}. ${currentRoute.formattedDistance()}, ${currentRoute.formattedDuration()}.",
                                                voiceEnabled
                                            )
                                            mapLibreRef?.animateCamera(
                                                CameraUpdateFactory.newCameraPosition(
                                                    CameraPosition.Builder()
                                                        .target(LatLng(userLat ?: currentRoute.originLat, userLng ?: currentRoute.originLng))
                                                        .zoom(15.2)
                                                        .tilt(42.0)
                                                        .build()
                                                ),
                                                800
                                            )
                                        } else {
                                            isNavigating = false
                                            BharatNavigationService.stop(context)
                                            statusBanner = "Navigation paused"
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isNavigating) Icons.Rounded.Stop else Icons.Rounded.Navigation,
                                    contentDescription = "Navigate",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
            }

            BottomTab.AI -> {
                BharatAiScreen(
                    palette = palette,
                    messages = aiMessages,
                    input = aiInput,
                    isCalculating = isCalculatingRoute,
                    isKeyboardOpen = isKeyboardOpen,
                    onInputChange = { aiInput = it },
                    onVoiceClick = { launchVoiceInput() },
                    onSend = { query ->
                        val trimmed = query.trim()
                        if (trimmed.isNotEmpty()) {
                            aiInput = ""
                            aiMessages.add(AiMessage(System.nanoTime(), true, trimmed))
                            scope.launch {
                                isCalculatingRoute = true
                                val (reply, route) = aiRouter.parseAndComputeRoad(
                                    trimmed, userLat, userLng, defaultVehicle, avoidTolls, offlineTarPath, context.cacheDir
                                )
                                isCalculatingRoute = false
                                aiMessages.add(AiMessage(System.nanoTime() + 1, false, reply, route))
                                if (route != null) {
                                    activeRoute = route
                                    onSpeak(reply, voiceEnabled)
                                }
                            }
                        }
                    },
                    onOpenOnMap = { route ->
                        keyboard?.hide()
                        activeRoute = route
                        activeTab = BottomTab.MAP
                        focusRouteOnMap(route)
                    },
                    onSwitchRouteMode = { route, vehicle, noToll ->
                        scope.launch {
                            isCalculatingRoute = true
                            val updated = aiRouter.computeRoadRoute(
                                route.originName, route.originLat, route.originLng,
                                route.destName, route.destLat, route.destLng,
                                vehicle, noToll, offlineTarPath, context.cacheDir
                            )
                            isCalculatingRoute = false
                            val reply = "${updated.originName} \u2192 ${updated.destName} (${vehicle.label}${if (noToll) ", Toll-Free" else ""}): ${updated.formattedDistance()}, ${updated.formattedDuration()} via ${updated.highwayName}."
                            aiMessages.add(AiMessage(System.nanoTime(), false, reply, updated))
                            activeRoute = updated
                        }
                    }
                )
            }

            BottomTab.SETTINGS -> {
                BharatSettingsScreen(
                    palette = palette,
                    isDark = isDark,
                    onToggleDark = {
                        isDark = !isDark
                        if (mapMode == BharatMapMode.STANDARD_DAY || mapMode == BharatMapMode.TWILIGHT_NIGHT) {
                            mapMode = if (isDark) BharatMapMode.TWILIGHT_NIGHT else BharatMapMode.STANDARD_DAY
                        }
                    },
                    selectedLang = selectedLang,
                    bilingualEnabled = bilingualEnabled,
                    onToggleBilingual = {
                        bilingualEnabled = it
                        prefs.edit().putBoolean("bilingual_labels", it).apply()
                    },
                    onOpenLanguagePicker = { showLanguageDialog = true },
                    onInstallVoicePack = onOpenVoiceInstaller,
                    surfaceMode = surfaceMode,
                    deviceTierLabel = deviceTier.label,
                    onSurfaceModeChange = {
                        surfaceMode = it
                        prefs.edit().putString("surface_mode", it.name).apply()
                    },
                    defaultVehicle = defaultVehicle,
                    onVehicleChange = {
                        defaultVehicle = it
                        prefs.edit().putString("vehicle", it.name).apply()
                    },
                    avoidTolls = avoidTolls,
                    onAvoidTollsChange = {
                        avoidTolls = it
                        prefs.edit().putBoolean("avoid_tolls", it).apply()
                    },
                    voiceEnabled = voiceEnabled,
                    onVoiceChange = {
                        voiceEnabled = it
                        prefs.edit().putBoolean("voice_enabled", it).apply()
                    },
                    packManager = packManager,
                    offlinePackActive = offlinePackPath != null,
                    offlinePlacesReady = offlinePlacesReady,
                    offlineRoutingReady = offlineTarPath != null,
                    downloadingPackId = downloadingPackId,
                    downloadProgress = downloadProgress,
                    onDownloadPack = { pack ->
                        if (downloadingPackId == null) {
                            ensureNotificationPermission()
                            downloadingPackId = pack.id
                            downloadProgress = 0
                            scope.launch {
                                val res = packManager.downloadPack(pack) { p -> downloadProgress = p }
                                downloadingPackId = null
                                res.onSuccess {
                                    offlinePackPath = packManager.activeOfflinePmTilesPath()
                                    offlineTarPath = packManager.activeOfflineValhallaTarPath()
                                    offlinePlacesReady = packManager.isFullPlacesDbReady()
                                    statusBanner = "${pack.title} installed and active."
                                }.onFailure { err ->
                                    statusBanner = err.message ?: "Pack download failed"
                                }
                            }
                        }
                    },
                    onDeletePack = { pack ->
                        packManager.deletePack(pack.fileName)
                        offlinePackPath = packManager.activeOfflinePmTilesPath()
                        offlineTarPath = packManager.activeOfflineValhallaTarPath()
                        offlinePlacesReady = packManager.isFullPlacesDbReady()
                        statusBanner = "Removed ${pack.title}"
                    },
                    onPayUpi = { amount ->
                        val ok = SupportUpiHelper.openAllUpiApps(context, amount)
                        if (!ok) {
                            SupportUpiHelper.copyUpiId(context)
                            statusBanner = "No UPI app found. Copied ${SupportUpiHelper.UPI_ID}."
                        }
                    },
                    onCopyUpi = {
                        SupportUpiHelper.copyUpiId(context)
                        statusBanner = "Copied ${SupportUpiHelper.UPI_ID}"
                    }
                )
            }
        }

        // 3. Bottom 3-Tab Floating Dock (Auto-hides cleanly when typing so input is never blocked)
        if (!isKeyboardOpen) {
            AdaptiveGlassSurface(
                palette = palette,
                shape = RoundedCornerShape(30.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .fillMaxWidth()
                    .height(64.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockTabItem(Icons.Rounded.Home, activeTab == BottomTab.MAP, palette, "Map") { activeTab = BottomTab.MAP }
                    DockTabItem(Icons.Rounded.AutoAwesome, activeTab == BottomTab.AI, palette, "Bharat AI") { activeTab = BottomTab.AI }
                    DockTabItem(Icons.Rounded.Settings, activeTab == BottomTab.SETTINGS, palette, "Settings") { activeTab = BottomTab.SETTINGS }
                }
            }
        }

        // 4-Mode Map Layers Modal
        if (showLayersDialog) {
            AlertDialog(
                onDismissRequest = { showLayersDialog = false },
                containerColor = palette.panelSolid,
                title = { Text("Map Style & Layers", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BharatMapMode.entries.forEach { mode ->
                            val selected = mapMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) palette.accentBlue.copy(alpha = 0.14f) else palette.chipFill)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) palette.accentBlue else Color.Transparent,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        mapMode = mode
                                        if (mode == BharatMapMode.STANDARD_DAY) isDark = false
                                        if (mode == BharatMapMode.TWILIGHT_NIGHT) isDark = true
                                        showLayersDialog = false
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mode.label, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(mode.subtitle, color = palette.textMuted, fontSize = 11.sp)
                                }
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = palette.accentBlue, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                        HorizontalDivider(color = palette.chipFill)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Bilingual Map Labels", color = palette.textPrimary, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                Text("English + ${selectedLang.englishName} on roads & towns", color = palette.textMuted, fontSize = 11.sp)
                            }
                            Switch(
                                checked = bilingualEnabled,
                                onCheckedChange = {
                                    bilingualEnabled = it
                                    prefs.edit().putBoolean("bilingual_labels", it).apply()
                                },
                                colors = bharatSwitchColors(palette)
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLayersDialog = false }) {
                        Text("Done", color = palette.accentBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }

        // 24 Indian Languages Picker Modal
        if (showLanguageDialog) {
            var langFilter by remember { mutableStateOf("") }
            val filtered = remember(langFilter) {
                if (langFilter.isBlank()) BharatLanguages.all
                else BharatLanguages.all.filter {
                    it.englishName.contains(langFilter, true) || it.nativeName.contains(langFilter, true)
                }
            }
            AlertDialog(
                onDismissRequest = { showLanguageDialog = false },
                containerColor = palette.panelSolid,
                title = { Text("Indian Languages (24)", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(modifier = Modifier.heightIn(max = 380.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.chipFill)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (langFilter.isEmpty()) {
                                Text("Search language (Tamil, Hindi, Urdu, Rajasthani...)", color = palette.textMuted, fontSize = 12.sp)
                            }
                            BasicTextField(
                                value = langFilter,
                                onValueChange = { langFilter = it },
                                singleLine = true,
                                textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
                                cursorBrush = SolidColor(palette.accentBlue),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(filtered, key = { it.code }) { lang ->
                                val picked = lang.code == selectedLang.code
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (picked) palette.accentBlue.copy(alpha = 0.14f) else palette.chipFill)
                                        .clickable {
                                            selectedLang = lang
                                            showLanguageDialog = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(lang.englishName, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(lang.nativeName, color = palette.textMuted, fontSize = 12.sp)
                                    }
                                    if (picked) Icon(Icons.Rounded.CheckCircle, null, tint = palette.accentBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLanguageDialog = false }) {
                        Text("Close", color = palette.accentBlue)
                    }
                }
            )
        }

        // Saved Places Modal
        if (showSavedDialog) {
            AlertDialog(
                onDismissRequest = { showSavedDialog = false },
                containerColor = palette.panelSolid,
                title = { Text("Saved Places", color = palette.textPrimary, fontWeight = FontWeight.SemiBold) },
                text = {
                    if (savedSpots.isEmpty()) {
                        Text("Tap Home, Work, or long-press anywhere on the map to save locations offline.", color = palette.textSecondary, fontSize = 14.sp)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            savedSpots.forEach { spot ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.chipFill)
                                        .clickable {
                                            showSavedDialog = false
                                            handleQuickSpot(spot.slot, spot.label)
                                        }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Place, null, tint = palette.accentBlue)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(spot.label, color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                                        Text(spot.subtitle, color = palette.textMuted, fontSize = 12.sp)
                                    }
                                    IconButton(onClick = {
                                        db.deleteSpot(spot.slot)
                                        savedSpots = db.getAllSavedSpots()
                                    }) {
                                        Icon(Icons.Rounded.DeleteOutline, "Remove", tint = palette.textMuted)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSavedDialog = false }) {
                        Text("Close", color = palette.accentBlue)
                    }
                }
            )
        }
    }
}

@Composable
private fun BharatMapCanvas(onMapReady: (MapLibreMap) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember { MapView(context).apply { onCreate(null) } }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    AndroidView(
        factory = {
            mapView.getMapAsync { map -> onMapReady(map) }
            mapView
        },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun DiscoveryChip(
    palette: BharatPalette,
    icon: ImageVector,
    label: String,
    iconTint: Color,
    onClick: () -> Unit
) {
    AdaptiveGlassSurface(
        palette = palette,
        shape = RoundedCornerShape(20.dp),
        elevation = 4.dp,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun MapSideFab(
    palette: BharatPalette,
    icon: ImageVector,
    tint: Color,
    contentDesc: String,
    onClick: () -> Unit
) {
    AdaptiveGlassSurface(
        palette = palette,
        shape = CircleShape,
        modifier = Modifier
            .size(46.dp)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun DockTabItem(
    icon: ImageVector,
    selected: Boolean,
    palette: BharatPalette,
    contentDesc: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(84.dp)
            .fillMaxHeight()
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (selected) palette.accentBlue else palette.textMuted,
            modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(if (selected) 26.dp else 0.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(palette.accentBlue)
        )
    }
}

@Composable
private fun BharatAiScreen(
    palette: BharatPalette,
    messages: List<AiMessage>,
    input: String,
    isCalculating: Boolean,
    isKeyboardOpen: Boolean,
    onInputChange: (String) -> Unit,
    onVoiceClick: () -> Unit,
    onSend: (String) -> Unit,
    onOpenOnMap: (RoutePlan) -> Unit,
    onSwitchRouteMode: (RoutePlan, VehicleProfile, Boolean) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, isKeyboardOpen) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val samples = listOf("Salem to Erode", "Kurumbalur to Visuvakudi Dam", "Perambalur to Chennai by bike")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBase.copy(alpha = 0.94f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (isKeyboardOpen) 10.dp else 90.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = palette.accentBlue, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Bharat AI", color = palette.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Offline Indian Route Assistant", color = palette.textMuted, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(samples) { prompt ->
                AdaptiveGlassSurface(
                    palette = palette,
                    shape = RoundedCornerShape(14.dp),
                    elevation = 3.dp,
                    modifier = Modifier.clickable { onSend(prompt) }
                ) {
                    Text(prompt, color = palette.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                ) {
                    AdaptiveGlassSurface(
                        palette = palette,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(if (msg.isUser) 0.84f else 0.96f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(msg.text, color = palette.textPrimary, fontSize = 14.sp, lineHeight = 20.sp)

                            msg.route?.let { r ->
                                Spacer(Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.chipFill)
                                        .padding(12.dp)
                                ) {
                                    Column {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "${r.originName} \u2192 ${r.destName}",
                                                color = palette.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(r.highwayName, color = palette.accentBlue, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "${r.formattedDistance()}  \u2022  ${r.formattedDuration()} (${r.vehicle.label})",
                                            color = palette.indiaGreen,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(r.note, color = palette.textMuted, fontSize = 11.sp)

                                        Spacer(Modifier.height(10.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = { onOpenOnMap(r) },
                                                colors = ButtonDefaults.buttonColors(containerColor = palette.accentBlue),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("View on Map", color = Color.White, fontSize = 12.sp)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val alt = if (r.vehicle == VehicleProfile.BIKE) VehicleProfile.CAR else VehicleProfile.BIKE
                                                    onSwitchRouteMode(r, alt, r.avoidTolls)
                                                },
                                                border = BorderStroke(1.dp, palette.textMuted.copy(alpha = 0.35f)),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(if (r.vehicle == VehicleProfile.BIKE) "By Car" else "By Bike", color = palette.textPrimary, fontSize = 12.sp)
                                            }
                                            OutlinedButton(
                                                onClick = { onSwitchRouteMode(r, r.vehicle, !r.avoidTolls) },
                                                border = BorderStroke(1.dp, palette.textMuted.copy(alpha = 0.35f)),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(if (r.avoidTolls) "With Tolls" else "No Tolls", color = palette.textPrimary, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isCalculating) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accentBlue)
                        Spacer(Modifier.width(8.dp))
                        Text("Computing road route...", color = palette.textMuted, fontSize = 13.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Input Bar (Lifts cleanly above keyboard via imePadding)
        AdaptiveGlassSurface(
            palette = palette,
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (input.isEmpty()) {
                        Text("Ask e.g. Salem to Erode...", color = palette.textMuted, fontSize = 14.sp)
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = onInputChange,
                        singleLine = true,
                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(palette.accentBlue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSend(input) }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                IconButton(onClick = onVoiceClick) {
                    Icon(Icons.Rounded.Mic, "Speak", tint = palette.textSecondary)
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.accentBlue)
                        .clickable { onSend(input) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.ArrowUpward, "Send", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun BharatSettingsScreen(
    palette: BharatPalette,
    isDark: Boolean,
    onToggleDark: () -> Unit,
    selectedLang: IndianLanguage,
    bilingualEnabled: Boolean,
    onToggleBilingual: (Boolean) -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onInstallVoicePack: () -> Unit,
    surfaceMode: SurfaceMode,
    deviceTierLabel: String,
    onSurfaceModeChange: (SurfaceMode) -> Unit,
    defaultVehicle: VehicleProfile,
    onVehicleChange: (VehicleProfile) -> Unit,
    avoidTolls: Boolean,
    onAvoidTollsChange: (Boolean) -> Unit,
    voiceEnabled: Boolean,
    onVoiceChange: (Boolean) -> Unit,
    packManager: PackManager,
    offlinePackActive: Boolean,
    offlinePlacesReady: Boolean,
    offlineRoutingReady: Boolean,
    downloadingPackId: String?,
    downloadProgress: Int,
    onDownloadPack: (MapPackInfo) -> Unit,
    onDeletePack: (MapPackInfo) -> Unit,
    onPayUpi: (String?) -> Unit,
    onCopyUpi: () -> Unit
) {
    var selectedDonationAmt by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBase.copy(alpha = 0.96f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", color = palette.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("BHARAT ROADS v0.2.0 \u2022 Zero Ads \u2022 Zero Telemetry", color = palette.textMuted, fontSize = 12.sp)
        }

        // Support Independent Development (Direct-to-UPI Apps)
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Favorite, null, tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(SupportUpiHelper.DISPLAY_NAME, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("100% Free & Ad-Free \u2022 Voluntary UPI Support", color = palette.textMuted, fontSize = 12.sp)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(null to "Any", "29" to "\u20B929", "50" to "\u20B950", "100" to "\u20B9100").forEach { (amt, label) ->
                            val picked = selectedDonationAmt == amt
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (picked) palette.accentBlue else palette.chipFill)
                                    .clickable { selectedDonationAmt = amt }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(label, color = if (picked) Color.White else palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onPayUpi(selectedDonationAmt) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accentBlue),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pay via UPI App", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onCopyUpi,
                            border = BorderStroke(1.dp, palette.textMuted.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = palette.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy ID", color = palette.textPrimary, fontSize = 12.sp)
                        }
                    }
                    Text("UPI ID: ${SupportUpiHelper.UPI_ID}", color = palette.textMuted, fontSize = 11.sp)
                }
            }
        }

        // Indian Languages & Bilingual Map Labels
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.chipFill)
                            .clickable(onClick = onOpenLanguagePicker)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Translate, null, tint = palette.accentBlue)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Map & Voice Language", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("${selectedLang.englishName} (${selectedLang.nativeName})", color = palette.accentBlue, fontSize = 12.sp)
                        }
                        Text("Change", color = palette.accentBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Bilingual Map Labels", color = palette.textPrimary, fontWeight = FontWeight.Medium)
                            Text("Show local Indian script under English names", color = palette.textMuted, fontSize = 12.sp)
                        }
                        Switch(checked = bilingualEnabled, onCheckedChange = onToggleBilingual, colors = bharatSwitchColors(palette))
                    }

                    OutlinedButton(
                        onClick = onInstallVoicePack,
                        border = BorderStroke(1.dp, palette.textMuted.copy(alpha = 0.3f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.VolumeUp, null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download Offline Indian Voice Pack", color = palette.textPrimary, fontSize = 12.sp)
                    }
                }
            }
        }

        // Offline Map Pack Manager
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        Text("Offline India Map Packs", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        val statusText = when {
                            offlinePackActive && offlinePlacesReady && offlineRoutingReady -> "Full 3-in-1 Offline Bundle Active"
                            offlinePackActive && offlinePlacesReady -> "Offline Map + Local Places DB Active"
                            offlinePackActive -> "Offline Vector Map Active \u2022 Tap Update for Full POIs & Routing"
                            else -> "Download Tamil Nadu bundle for 100% offline navigation"
                        }
                        Text(statusText, color = if (offlinePackActive) palette.indiaGreen else palette.textMuted, fontSize = 12.sp)
                    }

                    packManager.catalog.forEach { pack ->
                        val installed = packManager.isInstalled(pack.fileName)
                        val isDownloading = downloadingPackId == pack.id
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.chipFill)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pack.title, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(pack.regionNote, color = palette.textMuted, fontSize = 11.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                when {
                                    !pack.isAvailableNow -> Text("Soon", color = palette.textMuted, fontSize = 12.sp)
                                    isDownloading -> Text("$downloadProgress%", color = palette.accentBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    installed -> {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(packManager.getInstalledSizeMb(pack.fileName), color = palette.indiaGreen, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            IconButton(onClick = { onDownloadPack(pack) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Rounded.Refresh, "Update Pack", tint = palette.accentBlue, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onDeletePack(pack) }, modifier = Modifier.size(30.dp)) {
                                                Icon(Icons.Rounded.DeleteOutline, "Delete Pack", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                    else -> {
                                        Button(
                                            onClick = { onDownloadPack(pack) },
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.accentBlue),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Get", color = Color.White, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                            if (isDownloading) {
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { downloadProgress / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = palette.accentBlue
                                )
                            }
                        }
                    }
                }
            }
        }

        // Theme & Adaptive Glass Engine
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dark Twilight Mode", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text(if (isDark) "Night driving dark theme active" else "High-contrast daytime theme active", color = palette.textMuted, fontSize = 12.sp)
                        }
                        Switch(checked = isDark, onCheckedChange = { onToggleDark() }, colors = bharatSwitchColors(palette))
                    }

                    HorizontalDivider(color = palette.chipFill)

                    Column {
                        Text("Adaptive Glass Engine", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                        Text("Detected: $deviceTierLabel", color = palette.accentBlue, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        SurfaceMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSurfaceModeChange(mode) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = surfaceMode == mode, onClick = { onSurfaceModeChange(mode) }, colors = bharatRadioColors(palette))
                                Text(mode.label, color = palette.textSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        // Driving & Voice Defaults
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Indian Driving Preferences", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VehicleProfile.entries.forEach { v ->
                            val selected = v == defaultVehicle
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) palette.accentBlue else palette.chipFill)
                                    .clickable { onVehicleChange(v) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(v.label, color = if (selected) Color.White else palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Avoid Toll Plazas", color = palette.textPrimary, fontWeight = FontWeight.Medium)
                            Text("Prefer toll-free state and district highways", color = palette.textMuted, fontSize = 12.sp)
                        }
                        Switch(checked = avoidTolls, onCheckedChange = onAvoidTollsChange, colors = bharatSwitchColors(palette))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Offline Voice Guidance", color = palette.textPrimary, fontWeight = FontWeight.Medium)
                            Text("On-device Android speech (zero data usage)", color = palette.textMuted, fontSize = 12.sp)
                        }
                        Switch(checked = voiceEnabled, onCheckedChange = onVoiceChange, colors = bharatSwitchColors(palette))
                    }
                }
            }
        }

        // Clean Credits Footer
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("KK ATS \u2022 Advanced Tough Systems", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Crafted by Kiran Kishore in Tamil Nadu, India. Map data \u00A9 OpenStreetMap contributors. 100% offline-first, zero ads, zero tracking.",
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}