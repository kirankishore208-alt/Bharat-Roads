package com.kkats.bharatroads

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.kkats.bharatroads.data.IndianPlace
import com.kkats.bharatroads.data.MapPackInfo
import com.kkats.bharatroads.data.PackManager
import com.kkats.bharatroads.data.SavedSpot
import com.kkats.bharatroads.engine.AiMessage
import com.kkats.bharatroads.engine.BharatAiRouter
import com.kkats.bharatroads.engine.RoutePlan
import com.kkats.bharatroads.engine.VehicleProfile
import com.kkats.bharatroads.map.MapStyleBuilder
import com.kkats.bharatroads.ui.AdaptiveGlassSurface
import com.kkats.bharatroads.ui.BharatPalette
import com.kkats.bharatroads.ui.DeviceCapability
import com.kkats.bharatroads.ui.SurfaceMode
import com.kkats.bharatroads.ui.bharatPalette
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

enum class BottomTab { MAP, AI, SETTINGS }

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(applicationContext)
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
                onSpeak = { text, enabled ->
                    if (enabled && ttsReady) {
                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "bharat_ai")
                    }
                }
            )
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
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
    onSpeak: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val db = remember { BharatDatabase(context) }
    val aiRouter = remember { BharatAiRouter(db) }
    val packManager = remember { PackManager(context) }
    val deviceTier = remember { DeviceCapability.detectTier(context) }

    // Persisted Preferences
    var isDark by remember { mutableStateOf(prefs.getBoolean("is_dark", true)) }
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
    var highwayFocus by remember { mutableStateOf(false) }

    LaunchedEffect(isDark) {
        prefs.edit().putBoolean("is_dark", isDark).apply()
        onSyncSystemBars(isDark)
    }

    val glassActive = DeviceCapability.isGlassActive(surfaceMode, deviceTier)
    val palette = remember(isDark, glassActive) { bharatPalette(isDark, glassActive) }

    // Navigation & Map State
    var activeTab by remember { mutableStateOf(BottomTab.MAP) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<IndianPlace>>(emptyList()) }
    var activeRoute by remember { mutableStateOf<RoutePlan?>(null) }
    var isNavigating by remember { mutableStateOf(false) }
    var showSavedDialog by remember { mutableStateOf(false) }
    var savedSpots by remember { mutableStateOf(db.getAllSavedSpots()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    // Offline Pack State
    var offlinePackPath by remember { mutableStateOf(packManager.activeOfflinePmTilesPath()) }
    var downloadingPackId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableIntStateOf(0) }

    // Live GPS State (100% Native Android LocationManager â€” Zero Google Play Services)
    var userLat by remember { mutableStateOf<Double?>(null) }
    var userLng by remember { mutableStateOf<Double?>(null) }
    var speedKmh by remember { mutableIntStateOf(0) }
    var hasLocationPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    var mapLibreRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReadyToken by remember { mutableIntStateOf(0) }

    // Bharat AI Conversation
    var aiInput by remember { mutableStateOf("") }
    val aiMessages = remember {
        mutableStateListOf(
            AiMessage(
                id = 1L,
                isUser = false,
                text = "Vanakkam! I am Bharat AI (100% offline). Ask me any Indian route like \"I have to go from Salem to Erode\" or \"Kurumbalur to Trichy by bike\"."
            )
        )
    }

    // Location Permission Launcher
    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasLocationPerm = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    // Voice Speech Recognizer Launcher (Works offline when Android speech pack is installed)
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val (reply, route) = aiRouter.parseAndCompute(spoken, userLat, userLng, defaultVehicle, avoidTolls)
                aiMessages.add(AiMessage(System.nanoTime(), true, spoken))
                aiMessages.add(AiMessage(System.nanoTime() + 1, false, reply, route))
                if (route != null) {
                    activeRoute = route
                    onSpeak(reply, voiceEnabled)
                    activeTab = BottomTab.MAP
                } else {
                    activeTab = BottomTab.AI
                }
            }
        }
    }

    fun launchVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say e.g. From Salem to Erode")
        }
        runCatching { voiceLauncher.launch(intent) }.onFailure {
            statusBanner = "Voice input unavailable on this device â€” type in Bharat AI instead."
        }
    }

    // Start Native GPS Listener when permission granted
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
                                .zoom(15.2)
                                .bearing(if (location.hasBearing()) location.bearing.toDouble() else 0.0)
                                .tilt(42.0)
                                .build()
                        ),
                        500
                    )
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

    // Helper: Sync Route + User Dot overlays onto active MapLibre Style
    fun updateMapOverlays(map: MapLibreMap, style: Style) {
        val route = activeRoute
        val routeGeoJson = route?.toGeoJsonLine() ?: """{"type":"FeatureCollection","features":[]}"""
        val pinsGeoJson = if (route != null) {
            """{"type":"FeatureCollection","features":[
                {"type":"Feature","geometry":{"type":"Point","coordinates":[${route.originLng},${route.originLat}]}},
                {"type":"Feature","geometry":{"type":"Point","coordinates":[${route.destLng},${route.destLat}]}}
            ]}"""
        } else {
            """{"type":"FeatureCollection","features":[]}"""
        }
        val userGeoJson = if (userLat != null && userLng != null) {
            """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[$userLng,$userLat]}}]}"""
        } else {
            """{"type":"FeatureCollection","features":[]}"""
        }

        style.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(routeGeoJson)
        style.getSourceAs<GeoJsonSource>(SRC_PINS)?.setGeoJson(pinsGeoJson)
        style.getSourceAs<GeoJsonSource>(SRC_USER)?.setGeoJson(userGeoJson)
    }

    // Reload MapLibre Style when Dark/Light, Highway Focus, or Offline Pack changes
    LaunchedEffect(mapLibreRef, isDark, highwayFocus, offlinePackPath) {
        val map = mapLibreRef ?: return@LaunchedEffect
        val styleJson = MapStyleBuilder.buildStyleJson(isDark, highwayFocus, offlinePackPath)
        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
            if (style.getSource(SRC_ROUTE) == null) {
                style.addSource(GeoJsonSource(SRC_ROUTE, """{"type":"FeatureCollection","features":[]}"""))
                style.addLayer(
                    LineLayer(LYR_ROUTE_GLOW, SRC_ROUTE).withProperties(
                        PropertyFactory.lineColor(AndroidColor.parseColor("#3B82F6")),
                        PropertyFactory.lineWidth(12f),
                        PropertyFactory.lineOpacity(0.32f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                    )
                )
                style.addLayer(
                    LineLayer(LYR_ROUTE_CORE, SRC_ROUTE).withProperties(
                        PropertyFactory.lineColor(AndroidColor.parseColor("#60A5FA")),
                        PropertyFactory.lineWidth(5f),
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
                        PropertyFactory.circleStrokeColor(AndroidColor.parseColor("#2563EB")),
                        PropertyFactory.circleStrokeWidth(3f)
                    )
                )
            }
            if (style.getSource(SRC_USER) == null) {
                style.addSource(GeoJsonSource(SRC_USER, """{"type":"FeatureCollection","features":[]}"""))
                style.addLayer(
                    CircleLayer(LYR_USER_HALO, SRC_USER).withProperties(
                        PropertyFactory.circleColor(AndroidColor.parseColor("#3B82F6")),
                        PropertyFactory.circleRadius(14f),
                        PropertyFactory.circleOpacity(0.25f)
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
            updateMapOverlays(map, style)
            styleReadyToken++
        }
    }

    // Update Route & GPS Layers whenever route or GPS changes
    LaunchedEffect(activeRoute, userLat, userLng, styleReadyToken) {
        val map = mapLibreRef ?: return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect
        if (style.isFullyLoaded) {
            updateMapOverlays(map, style)
        }
    }

    // Fit camera smoothly to active route
    fun focusRouteOnMap(route: RoutePlan) {
        val map = mapLibreRef ?: return
        val bounds = LatLngBounds.Builder()
            .include(LatLng(route.originLat, route.originLng))
            .include(LatLng(route.destLat, route.destLng))
            .build()
        map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 120, 260, 120, 320), 850)
    }

    fun selectPlaceForRoute(place: IndianPlace) {
        val startLat = userLat ?: 11.2465
        val startLng = userLng ?: 78.8072
        val startName = if (userLat != null) "Your Location" else "Kurumbalur"
        val route = aiRouter.computeRoute(
            originName = startName,
            originLat = startLat,
            originLng = startLng,
            destName = place.name,
            destLat = place.lat,
            destLng = place.lng,
            vehicle = defaultVehicle,
            avoidTolls = avoidTolls
        )
        activeRoute = route
        searchQuery = place.name
        searchResults = emptyList()
        focusRouteOnMap(route)
    }

    fun handleQuickSpot(slot: String, labelFallback: String) {
        val existing = db.getSpot(slot)
        if (existing != null) {
            val startLat = userLat ?: 11.2465
            val startLng = userLng ?: 78.8072
            val route = aiRouter.computeRoute(
                originName = if (userLat != null) "Your Location" else "Kurumbalur",
                originLat = startLat,
                originLng = startLng,
                destName = existing.label,
                destLat = existing.lat,
                destLng = existing.lng,
                vehicle = defaultVehicle,
                avoidTolls = avoidTolls
            )
            activeRoute = route
            focusRouteOnMap(route)
        } else {
            // Save current GPS or Kurumbalur as Home/Work immediately on first tap
            val saveLat = userLat ?: 11.2465
            val saveLng = userLng ?: 78.8072
            val sub = if (userLat != null) "Saved from GPS" else "Kurumbalur, Tamil Nadu"
            db.saveSpot(SavedSpot(slot, labelFallback, sub, saveLat, saveLng))
            savedSpots = db.getAllSavedSpots()
            statusBanner = "$labelFallback saved! Tap again anytime to navigate."
        }
    }

    // Root Surface
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBase)
    ) {
        // 1. Always-Mounted Full-Bleed MapLibre 60fps Canvas (Instant Tab Switching!)
        BharatMapCanvas(
            onMapReady = { map ->
                mapLibreRef = map
                map.uiSettings.isCompassEnabled = false
                map.uiSettings.isLogoEnabled = false
                map.uiSettings.isAttributionEnabled = false
                map.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(11.2465, 78.8072)) // Starts centered on Tamil Nadu / Perambalur
                    .zoom(7.2)
                    .build()
            }
        )

        // 2. Active Tab Overlays
        when (activeTab) {
            BottomTab.MAP -> {
                // Top Search Pill + Quick Pills (Home / Work / Saved)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Search Pill
                    AdaptiveGlassSurface(
                        palette = palette,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search places in India...",
                                        color = palette.textMuted,
                                        fontSize = 15.sp
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { q ->
                                        searchQuery = q
                                        searchResults = if (q.length >= 2) db.searchPlaces(q) else emptyList()
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = palette.textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(palette.accentBlue),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        val first = db.searchPlaces(searchQuery).firstOrNull()
                                        if (first != null) selectPlaceForRoute(first)
                                    }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = ""; searchResults = emptyList() },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, "Clear", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(
                                onClick = { launchVoiceInput() },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.Mic, "Voice Bharat AI", tint = palette.textPrimary, modifier = Modifier.size(22.dp))
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Home | Work | Saved Quick Pill Bar (Exact Mockup Layout)
                    AdaptiveGlassSurface(
                        palette = palette,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth(0.92f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QuickPillButton(
                                icon = Icons.Rounded.Home,
                                label = "Home",
                                iconTint = palette.accentGlow,
                                palette = palette,
                                onClick = { handleQuickSpot("HOME", "Home") }
                            )
                            QuickPillButton(
                                icon = Icons.Rounded.Work,
                                label = "Work",
                                iconTint = palette.textSecondary,
                                palette = palette,
                                onClick = { handleQuickSpot("WORK", "Work") }
                            )
                            QuickPillButton(
                                icon = Icons.Rounded.Star,
                                label = "Saved",
                                iconTint = palette.saffron,
                                palette = palette,
                                onClick = {
                                    savedSpots = db.getAllSavedSpots()
                                    showSavedDialog = true
                                }
                            )
                        }
                    }

                    // Instant Offline Search Dropdown
                    AnimatedVisibility(visible = searchResults.isNotEmpty()) {
                        AdaptiveGlassSurface(
                            palette = palette,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                searchResults.take(5).forEach { place ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectPlaceForRoute(place) }
                                            .padding(horizontal = 16.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.LocationOn,
                                            contentDescription = null,
                                            tint = palette.accentBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(place.name, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text(place.subtitle, color = palette.textMuted, fontSize = 12.sp)
                                        }
                                        Text(place.category, color = palette.accentGlow, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }

                    // Offline Pack Indicator / Status Toast
                    AnimatedVisibility(visible = statusBanner != null) {
                        statusBanner?.let { msg ->
                            AdaptiveGlassSurface(
                                palette = palette,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .clickable { statusBanner = null }
                            ) {
                                Text(
                                    text = msg,
                                    color = palette.textPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                // Right Floating Vertical Stack: Day/Night Toggle, Compass, Layers, Locate Me
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp, top = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Mandatory 1-Tap Day / Night Toggle
                    MapSideFab(
                        palette = palette,
                        icon = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        tint = if (isDark) Color(0xFFFBBF24) else Color(0xFF1D4ED8),
                        contentDesc = "Toggle Day/Night Map",
                        onClick = { isDark = !isDark }
                    )
                    // Compass Reset North
                    MapSideFab(
                        palette = palette,
                        icon = Icons.Rounded.Explore,
                        tint = Color(0xFFEF4444),
                        contentDesc = "Reset Compass North",
                        onClick = {
                            mapLibreRef?.let { m ->
                                val pos = m.cameraPosition
                                m.animateCamera(
                                    CameraUpdateFactory.newCameraPosition(
                                        CameraPosition.Builder(pos).bearing(0.0).tilt(0.0).build()
                                    ),
                                    450
                                )
                            }
                        }
                    )
                    // Layers (Highway Focus Toggle)
                    MapSideFab(
                        palette = palette,
                        icon = Icons.Rounded.Layers,
                        tint = if (highwayFocus) palette.accentBlue else palette.textPrimary,
                        contentDesc = "Toggle Highway Focus",
                        onClick = {
                            highwayFocus = !highwayFocus
                            statusBanner = if (highwayFocus) "Highway Focus ON (NH/SH emphasized)" else "Standard Full-Detail Map"
                        }
                    )
                    // Locate Me (GPS Lock)
                    MapSideFab(
                        palette = palette,
                        icon = Icons.Rounded.MyLocation,
                        tint = palette.accentGlow,
                        contentDesc = "Locate Me",
                        onClick = {
                            if (!hasLocationPerm) {
                                locPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            } else {
                                val lat = userLat ?: 11.2465
                                val lng = userLng ?: 78.8072
                                mapLibreRef?.animateCamera(
                                    CameraUpdateFactory.newCameraPosition(
                                        CameraPosition.Builder().target(LatLng(lat, lng)).zoom(14.5).build()
                                    ),
                                    700
                                )
                            }
                        }
                    )
                }

                // Active Navigation Live Speed Badge (Bottom-Left above ETA bar)
                if (isNavigating) {
                    AdaptiveGlassSurface(
                        palette = palette,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, bottom = 186.dp)
                            .size(64.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("$speedKmh", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                            Text("km/h", color = palette.textMuted, fontSize = 10.sp)
                        }
                    }
                }

                // Floating Route Summary ETA Card (Exact Mockup Bottom Card)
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
                            // Vehicle Mode Switcher Icon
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
                                        activeRoute = aiRouter.computeRoute(
                                            currentRoute.originName,
                                            currentRoute.originLat,
                                            currentRoute.originLng,
                                            currentRoute.destName,
                                            currentRoute.destLat,
                                            currentRoute.destLng,
                                            nextVehicle,
                                            currentRoute.avoidTolls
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

                            Spacer(Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentRoute.formattedDuration(),
                                    color = palette.textPrimary,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${currentRoute.formattedDistance()} â€¢ ${currentRoute.highwayName}",
                                    color = palette.textSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${currentRoute.originName} â†’ ${currentRoute.destName}",
                                    color = palette.textMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(Modifier.width(8.dp))

                            // Close route button
                            IconButton(
                                onClick = {
                                    isNavigating = false
                                    activeRoute = null
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Close Route", tint = palette.textMuted, modifier = Modifier.size(18.dp))
                            }

                            Spacer(Modifier.width(4.dp))

                            // Blue Circular Start/Stop Navigation Button (Exact Mockup Match)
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
                                            if (!hasLocationPerm) {
                                                locPermLauncher.launch(
                                                    arrayOf(
                                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                                    )
                                                )
                                            }
                                            isNavigating = true
                                            onSpeak(
                                                "Starting navigation to ${currentRoute.destName}. Distance ${currentRoute.formattedDistance()}, estimated time ${currentRoute.formattedDuration()}.",
                                                voiceEnabled
                                            )
                                            mapLibreRef?.animateCamera(
                                                CameraUpdateFactory.newCameraPosition(
                                                    CameraPosition.Builder()
                                                        .target(LatLng(userLat ?: currentRoute.originLat, userLng ?: currentRoute.originLng))
                                                        .zoom(14.8)
                                                        .tilt(40.0)
                                                        .build()
                                                ),
                                                800
                                            )
                                        } else {
                                            isNavigating = false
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
                    onInputChange = { aiInput = it },
                    onVoiceClick = { launchVoiceInput() },
                    onSend = { query ->
                        val trimmed = query.trim()
                        if (trimmed.isNotEmpty()) {
                            aiInput = ""
                            aiMessages.add(AiMessage(System.nanoTime(), true, trimmed))
                            val (reply, route) = aiRouter.parseAndCompute(trimmed, userLat, userLng, defaultVehicle, avoidTolls)
                            aiMessages.add(AiMessage(System.nanoTime() + 1, false, reply, route))
                            if (route != null) onSpeak(reply, voiceEnabled)
                        }
                    },
                    onOpenOnMap = { route ->
                        activeRoute = route
                        activeTab = BottomTab.MAP
                        focusRouteOnMap(route)
                    },
                    onSwitchRouteMode = { route, vehicle, noToll ->
                        val updated = aiRouter.computeRoute(
                            route.originName, route.originLat, route.originLng,
                            route.destName, route.destLat, route.destLng,
                            vehicle, noToll
                        )
                        val reply = "${updated.originName} â†’ ${updated.destName} (${vehicle.label}${if (noToll) ", Avoid Tolls" else ""}): ${updated.formattedDistance()}, ~${updated.formattedDuration()} via ${updated.highwayName}."
                        aiMessages.add(AiMessage(System.nanoTime(), false, reply, updated))
                        activeRoute = updated
                    }
                )
            }

            BottomTab.SETTINGS -> {
                BharatSettingsScreen(
                    palette = palette,
                    isDark = isDark,
                    onToggleDark = { isDark = !isDark },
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
                    downloadingPackId = downloadingPackId,
                    downloadProgress = downloadProgress,
                    onDownloadPack = { pack ->
                        if (downloadingPackId == null) {
                            downloadingPackId = pack.id
                            downloadProgress = 0
                            scope.launch {
                                val res = packManager.downloadPack(pack) { p -> downloadProgress = p }
                                downloadingPackId = null
                                res.onSuccess {
                                    offlinePackPath = packManager.activeOfflinePmTilesPath()
                                    statusBanner = "${pack.title} installed â€” 100% offline vector map active!"
                                }.onFailure { err ->
                                    statusBanner = err.message ?: "Pack download failed"
                                }
                            }
                        }
                    },
                    onDeletePack = { pack ->
                        packManager.deletePack(pack.fileName)
                        offlinePackPath = packManager.activeOfflinePmTilesPath()
                        statusBanner = "Removed ${pack.title}"
                    }
                )
            }
        }

        // 3. Bottom 3-Tab Floating Dock (Exact Mockup: Home | âœ¦ Bharat AI | Settings)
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
                DockTabItem(
                    icon = Icons.Rounded.Home,
                    selected = activeTab == BottomTab.MAP,
                    palette = palette,
                    contentDesc = "Map Home",
                    onClick = { activeTab = BottomTab.MAP }
                )
                DockTabItem(
                    icon = Icons.Rounded.AutoAwesome,
                    selected = activeTab == BottomTab.AI,
                    palette = palette,
                    contentDesc = "Bharat AI",
                    onClick = { activeTab = BottomTab.AI }
                )
                DockTabItem(
                    icon = Icons.Rounded.Settings,
                    selected = activeTab == BottomTab.SETTINGS,
                    palette = palette,
                    contentDesc = "Settings",
                    onClick = { activeTab = BottomTab.SETTINGS }
                )
            }
        }

        // Saved Places Modal
        if (showSavedDialog) {
            AlertDialog(
                onDismissRequest = { showSavedDialog = false },
                containerColor = palette.panelSolid,
                title = { Text("Saved Places", color = palette.textPrimary, fontWeight = FontWeight.SemiBold) },
                text = {
                    if (savedSpots.isEmpty()) {
                        Text(
                            "Tap Home or Work on the map bar to save your current location offline.",
                            color = palette.textSecondary,
                            fontSize = 14.sp
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
    val mapView = remember {
        MapView(context).apply { onCreate(null) }
    }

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
private fun QuickPillButton(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    palette: BharatPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
            tint = if (selected) palette.accentGlow else palette.textMuted,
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
    onInputChange: (String) -> Unit,
    onVoiceClick: () -> Unit,
    onSend: (String) -> Unit,
    onOpenOnMap: (RoutePlan) -> Unit,
    onSwitchRouteMode: (RoutePlan, VehicleProfile, Boolean) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    val samples = listOf(
        "I have to go from Salem to Erode",
        "Kurumbalur to Trichy by bike",
        "Perambalur to Chennai",
        "Bengaluru to New Delhi"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBase.copy(alpha = 0.88f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 90.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = palette.accentGlow, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Bharat AI", color = palette.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("100% Offline Indian Route Assistant", color = palette.textMuted, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(12.dp))

        // Quick Tap Suggestions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            samples.take(2).forEach { prompt ->
                AdaptiveGlassSurface(
                    palette = palette,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSend(prompt) }
                ) {
                    Text(
                        text = prompt,
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Chat List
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
                        modifier = Modifier.fillMaxWidth(if (msg.isUser) 0.82f else 0.96f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = msg.text,
                                color = palette.textPrimary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )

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
                                            Text("${r.originName} â†’ ${r.destName}", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text(r.highwayName, color = palette.accentGlow, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "${r.formattedDistance()}  â€¢  ${r.formattedDuration()} (${r.vehicle.label})",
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
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(
                                                    if (r.vehicle == VehicleProfile.BIKE) "By Car" else "By Bike",
                                                    color = palette.textPrimary,
                                                    fontSize = 12.sp
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = { onSwitchRouteMode(r, r.vehicle, !r.avoidTolls) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(
                                                    if (r.avoidTolls) "With Tolls" else "No Tolls",
                                                    color = palette.textPrimary,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Input Bar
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
    downloadingPackId: String?,
    downloadProgress: Int,
    onDownloadPack: (MapPackInfo) -> Unit,
    onDeletePack: (MapPackInfo) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bgBase.copy(alpha = 0.92f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", color = palette.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("BHARAT ROADS v0.1.0 â€¢ Zero Ads â€¢ Zero Telemetry", color = palette.textMuted, fontSize = 12.sp)
        }

        // Day / Night & Surface Adaptation
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dark Twilight Mode", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (isDark) "Night driving dark theme active" else "High-contrast daytime theme active",
                                color = palette.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Switch(checked = isDark, onCheckedChange = { onToggleDark() })
                    }

                    HorizontalDivider(color = palette.chipFill)

                    Column {
                        Text("Adaptive Glass Engine", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                        Text("Detected: $deviceTierLabel", color = palette.accentGlow, fontSize = 11.sp)
                        Spacer(Modifier.height(8.dp))
                        SurfaceMode.entries.forEach { mode ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSurfaceModeChange(mode) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = surfaceMode == mode, onClick = { onSurfaceModeChange(mode) })
                                Text(mode.label, color = palette.textSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        // Offline Map Pack Manager
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(22.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Offline India Map Packs", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(
                                if (offlinePackActive) "Offline PMTiles Active (Airplane Mode Ready)" else "Download Tamil Nadu pack for 100% offline streets",
                                color = if (offlinePackActive) palette.indiaGreen else palette.textMuted,
                                fontSize = 12.sp
                            )
                        }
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
                                    !pack.isAvailableNow -> {
                                        Text("Soon", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                    isDownloading -> {
                                        Text("$downloadProgress%", color = palette.accentGlow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                    installed -> {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(packManager.getInstalledSizeMb(pack.fileName), color = palette.indiaGreen, fontSize = 11.sp)
                                            IconButton(onClick = { onDeletePack(pack) }, modifier = Modifier.size(32.dp)) {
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
                                            Text("Download", color = Color.White, fontSize = 12.sp)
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

        // Vehicle & Voice Defaults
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
                                Text(
                                    v.label,
                                    color = if (selected) Color.White else palette.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Avoid Toll Plazas", color = palette.textPrimary, fontWeight = FontWeight.Medium)
                            Text("Prefer toll-free state & district roads", color = palette.textMuted, fontSize = 12.sp)
                        }
                        Switch(checked = avoidTolls, onCheckedChange = onAvoidTollsChange)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Offline Voice Guidance", color = palette.textPrimary, fontWeight = FontWeight.Medium)
                            Text("Uses on-device Android TTS (zero data)", color = palette.textMuted, fontSize = 12.sp)
                        }
                        Switch(checked = voiceEnabled, onCheckedChange = onVoiceChange)
                    }
                }
            }
        }

        // Credits
        item {
            AdaptiveGlassSurface(palette = palette, shape = RoundedCornerShape(20.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("KK ATS â€¢ Advanced Tough Systems", color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Crafted by Kiran Kishore in Tamil Nadu, India. Map data Â© OpenStreetMap contributors. 100% offline-first, zero ads, zero tracking.",
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}