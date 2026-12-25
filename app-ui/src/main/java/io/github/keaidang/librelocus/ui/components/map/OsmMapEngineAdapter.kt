package io.github.keaidang.librelocus.ui.components.map

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import io.github.keaidang.librelocus.data.model.AppMapType
import io.github.keaidang.librelocus.ui.BuildConfig
import io.github.keaidang.librelocus.ui.components.AppMapController
import io.github.keaidang.librelocus.ui.components.AppMapMarker
import io.github.keaidang.librelocus.ui.components.MarkerType
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File

internal const val OSM_USER_AGENT =
    "LibreLocus/${BuildConfig.VERSION_NAME} (https://github.com/keaidang/LibreLocus)"

private fun ensureOsmConfigured(context: Context) {
    val appContext = context.applicationContext
    val config = Configuration.getInstance()
    config.load(
        appContext,
        appContext.getSharedPreferences("osmdroid", Context.MODE_PRIVATE)
    )
    config.userAgentValue = OSM_USER_AGENT
    val basePath = File(appContext.cacheDir, "osmdroid")
    val tileCache = File(basePath, "tiles")
    if (!tileCache.exists()) {
        tileCache.mkdirs()
    }
    config.osmdroidBasePath = basePath
    config.osmdroidTileCache = tileCache
}

class OsmMapControllerImpl(
    private val map: MapView,
    private val context: Context
) : AppMapController {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isDarkMode: Boolean = false
    private var cameraFinishListener: ((Double, Double) -> Unit)? = null
    private var cameraMoveListener: ((Double, Double) -> Unit)? = null

    private val idleRunnable = Runnable {
        val center = map.mapCenter
        val gcj = wgs84ToGcj02(center.latitude, center.longitude)
        cameraFinishListener?.invoke(gcj.first, gcj.second)
    }

    private val mapListener = object : MapListener {
        override fun onScroll(event: ScrollEvent?): Boolean {
            dispatchCameraUpdate()
            return false
        }

        override fun onZoom(event: ZoomEvent?): Boolean {
            dispatchCameraUpdate()
            return false
        }
    }

    init {
        map.addMapListener(mapListener)
    }

    private fun dispatchCameraUpdate() {
        val center = map.mapCenter
        val gcj = wgs84ToGcj02(center.latitude, center.longitude)
        cameraMoveListener?.invoke(gcj.first, gcj.second)
        mainHandler.removeCallbacks(idleRunnable)
        mainHandler.postDelayed(idleRunnable, CAMERA_IDLE_DEBOUNCE_MS)
    }

    fun release() {
        mainHandler.removeCallbacks(idleRunnable)
        map.removeMapListener(mapListener)
    }

    override fun setDarkMode(isDark: Boolean, context: Context) {
        isDarkMode = isDark
        val tilesOverlay = map.overlayManager.tilesOverlay
        tilesOverlay.setColorFilter(if (isDark) TilesOverlay.INVERT_COLORS else null)
        tilesOverlay.loadingBackgroundColor = if (isDark) Color.rgb(24, 24, 28) else Color.rgb(242, 239, 233)
        tilesOverlay.loadingLineColor = if (isDark) Color.rgb(48, 48, 56) else Color.rgb(220, 217, 210)
        map.invalidate()
    }

    override fun clear() {
        map.overlays.clear()
        map.invalidate()
    }

    override fun addPolyline(points: List<Pair<Double, Double>>, colorInt: Int, width: Float) {
        if (points.isEmpty()) return
        val geoPoints = points.map {
            val wgs = gcj02ToWgs84(it.first, it.second)
            GeoPoint(wgs.first, wgs.second)
        }
        val polyline = Polyline(map).apply {
            setPoints(geoPoints)
            outlinePaint.color = colorInt
            outlinePaint.strokeWidth = width
            outlinePaint.isAntiAlias = true
        }
        map.overlays.add(polyline)
        map.invalidate()
    }

    override fun addCircle(
        lat: Double,
        lng: Double,
        radius: Double,
        fillColorInt: Int,
        strokeColorInt: Int,
        strokeWidth: Float
    ) {
        val wgs = gcj02ToWgs84(lat, lng)
        val circlePoints = Polygon.pointsAsCircle(GeoPoint(wgs.first, wgs.second), radius)
        val polygon = Polygon(map).apply {
            points = circlePoints
            fillPaint.color = fillColorInt
            outlinePaint.color = strokeColorInt
            outlinePaint.strokeWidth = strokeWidth
            outlinePaint.isAntiAlias = true
            setOnClickListener { _, _, _ -> false }
        }
        map.overlays.add(polygon)
        map.invalidate()
    }

    override fun addMarker(
        lat: Double,
        lng: Double,
        title: String,
        type: MarkerType
    ): AppMapMarker {
        val bitmap = GaodeMarkerHelper.getMarkerBitmap(context, title, type)
        val wgs = gcj02ToWgs84(lat, lng)
        val marker = Marker(map).apply {
            position = GeoPoint(wgs.first, wgs.second)
            this.title = title
            icon = BitmapDrawable(context.resources, bitmap)
            setAnchor(Marker.ANCHOR_CENTER, 0.9f)
            infoWindow = null
            setOnMarkerClickListener { _, _ -> false }
        }
        map.overlays.add(marker)
        map.invalidate()
        return object : AppMapMarker {
            override fun setPosition(lat: Double, lng: Double) {
                val w = gcj02ToWgs84(lat, lng)
                marker.position = GeoPoint(w.first, w.second)
                map.invalidate()
            }
        }
    }

    override fun animateCamera(lat: Double, lng: Double, zoom: Float?) {
        val wgs = gcj02ToWgs84(lat, lng)
        val point = GeoPoint(wgs.first, wgs.second)
        if (zoom != null) {
            map.controller.animateTo(point, zoom.toDouble(), CAMERA_ANIMATE_MS)
        } else {
            map.controller.animateTo(point)
        }
    }

    override fun moveCamera(lat: Double, lng: Double, zoom: Float?) {
        val wgs = gcj02ToWgs84(lat, lng)
        val point = GeoPoint(wgs.first, wgs.second)
        if (zoom != null) {
            map.controller.setZoom(zoom.toDouble())
        }
        map.controller.setCenter(point)
        map.invalidate()
    }

    override fun fitBounds(points: List<Pair<Double, Double>>, padding: Int) {
        fitBounds(points, padding, padding, padding, padding)
    }

    override fun fitBounds(
        points: List<Pair<Double, Double>>,
        paddingLeft: Int,
        paddingTop: Int,
        paddingRight: Int,
        paddingBottom: Int
    ) {
        if (points.isEmpty()) return
        if (points.size == 1) {
            val single = points[0]
            animateCamera(single.first, single.second, 16f)
            return
        }
        val geoPoints = points.map {
            val wgs = gcj02ToWgs84(it.first, it.second)
            GeoPoint(wgs.first, wgs.second)
        }
        val box = BoundingBox.fromGeoPointsSafe(geoPoints)
        val border = maxOf(paddingLeft, paddingTop, paddingRight, paddingBottom).coerceAtLeast(32)
        val applyZoom = Runnable {
            try {
                map.zoomToBoundingBox(box, true, border)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        if (map.width > 0 && map.height > 0) {
            applyZoom.run()
        } else {
            map.post(applyZoom)
        }
    }

    override val cameraTargetLat: Double?
        get() = wgs84ToGcj02(map.mapCenter.latitude, map.mapCenter.longitude).first

    override val cameraTargetLng: Double?
        get() = wgs84ToGcj02(map.mapCenter.latitude, map.mapCenter.longitude).second

    override fun setOnCameraChangeListener(onFinish: (lat: Double, lng: Double) -> Unit) {
        cameraFinishListener = onFinish
    }

    override fun setOnCameraMoveListener(onMove: (lat: Double, lng: Double) -> Unit) {
        cameraMoveListener = onMove
    }

    override fun disableUiControls() {
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        map.setMultiTouchControls(true)
    }

    override fun setMapType(type: AppMapType) {
        // 标准 OSM 免 Key 瓦片仅提供平面底图，卫星 / 3D 模式平滑回退到标准图源
        if (map.tileProvider.tileSource != TileSourceFactory.MAPNIK) {
            map.setTileSource(TileSourceFactory.MAPNIK)
        }
        map.invalidate()
    }

    private companion object {
        const val CAMERA_IDLE_DEBOUNCE_MS = 150L
        const val CAMERA_ANIMATE_MS = 350L
    }
}

@Composable
fun OsmMapViewContainer(
    context: Context,
    lifecycleOwner: LifecycleOwner,
    isDark: Boolean,
    modifier: Modifier,
    onMapReady: (AppMapController) -> Unit,
    onControllerCreated: (AppMapController) -> Unit
) {
    val mapView = remember {
        ensureOsmConfigured(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 20.0
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            // 默认初始视角（北京天安门，WGS-84）
            controller.setZoom(14.0)
            controller.setCenter(GeoPoint(39.9087, 116.3975))
            setOnTouchListener { v, _ ->
                v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
    }

    val controller = remember(mapView) {
        OsmMapControllerImpl(mapView, context)
    }

    DisposableEffect(lifecycleOwner.lifecycle, mapView, controller) {
        onControllerCreated(controller)
        controller.setDarkMode(isDark, context)
        onMapReady(controller)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
            mapView.onPause()
            mapView.onDetach()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )
        // 按 OpenStreetMap 协议要求保留署名
        val badgeBg = if (isDark) {
            androidx.compose.ui.graphics.Color(0x99000000)
        } else {
            androidx.compose.ui.graphics.Color(0xB3FFFFFF)
        }
        val badgeText = if (isDark) {
            androidx.compose.ui.graphics.Color(0xFFE0E0E0)
        } else {
            androidx.compose.ui.graphics.Color(0xFF333333)
        }
        Text(
            text = "© OpenStreetMap contributors",
            fontSize = 9.sp,
            color = badgeText,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = 4.dp)
                .background(badgeBg, RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}
