package io.github.tomasmendes94.everything.core.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.tomasmendes94.everything.core.ui.GUTTER
import io.github.tomasmendes94.everything.core.ui.Palette
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.coalesce
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.symbolSortKey
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textMaxWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textOptional
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/** A free map of OpenStreetMap data, without an account or a key: https://openfreemap.org */
private const val STYLE = "https://tiles.openfreemap.org/styles/positron"
private const val STOPS = "stops"
private const val ID = "id"
private const val ICON = "icon"
private const val TITLE = "title"
private const val ORDER = "order"

/** A place on the map. It shows [icon], or the short [label] when there is no icon. */
data class MapStop(
    val id: String,
    val lat: Double,
    val lng: Double,
    val title: String,
    @param:DrawableRes val icon: Int? = null,
    val label: String = "",
    /** Drawn with a broken line, because only the town is known. */
    val isNear: Boolean = false,
    /** Filled, and a tap does nothing, such as your home. */
    val isMark: Boolean = false,
)

/** A map of Lisbon with the [stops]; those in [chosen] are bigger. A tap gives every stop under the finger, or none. [note] is shown above it, or [offline] when the map does not load. */
@Composable
fun StopMap(stops: List<MapStop>, chosen: List<String>, description: String, note: String?, offline: String, onChoose: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = rememberMapView()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var hasFailed by remember { mutableStateOf(false) }
    val choose by rememberUpdatedState(onChoose)
    val marks by rememberUpdatedState(stops.filter { it.isMark }.map { it.id })

    LaunchedEffect(view) {
        view.addOnDidFailLoadingMapListener { hasFailed = true }
        view.addOnDidFinishLoadingMapListener { hasFailed = false }
        view.getMapAsync { ready ->
            ready.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isLogoEnabled = false
                val edge = (8 * context.resources.displayMetrics.density).toInt()
                setAttributionMargins(edge, edge, edge, edge)
            }
            ready.moveCamera(CameraUpdateFactory.newLatLngZoom(LISBON, 10.0))
            ready.setStyle(Style.Builder().fromUri(STYLE)) {
                it.inPortuguese()
                style = it
            }
            ready.addOnMapClickListener { at ->
                val point = ready.projection.toScreenLocation(at)
                val finger = 20 * context.resources.displayMetrics.density
                val hit = ready.queryRenderedFeatures(RectF(point.x - finger, point.y - finger, point.x + finger, point.y + finger), STOPS)
                choose(hit.map { it.getStringProperty(ID) }.distinct() - marks.toSet())
                true
            }
            map = ready
        }
    }
    LaunchedEffect(style, stops, chosen) { style?.show(context, stops, chosen) }
    // Where they all are. One that you came for is in the middle.
    LaunchedEffect(map, stops.map { it.id }) {
        val ready = map ?: return@LaunchedEffect
        view.post { ready.lookAt(stops.filter { it.id in chosen }.ifEmpty { stops }, (56 * context.resources.displayMetrics.density).toInt()) }
    }

    Box(modifier) {
        AndroidView({ view }, Modifier.fillMaxSize().semantics { contentDescription = description })
        val words = if (hasFailed) offline else note
        if (words != null) {
            Text(
                words, Modifier.align(Alignment.TopCenter).fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = GUTTER, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val LISBON = LatLng(38.735, -9.17)

private fun MapLibreMap.lookAt(stops: List<MapStop>, padding: Int) {
    val points = stops.map { LatLng(it.lat, it.lng) }.distinct()
    when (points.size) {
        0 -> return
        1 -> moveCamera(CameraUpdateFactory.newLatLngZoom(points.single(), 11.8))
        else -> moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(points).build(), padding))
    }
}

/** The map's own names are in English where there is one, such as Tagus River. */
private fun Style.inPortuguese() = layers.filterIsInstance<SymbolLayer>().filter { it.id.startsWith("label_") || it.id.startsWith("water") }
    .forEach { it.setProperties(textField(coalesce(get("name:pt"), get("name")))) }

private fun Style.show(context: Context, stops: List<MapStop>, chosen: List<String>) {
    val features = stops.map { stop ->
        val isChosen = stop.id in chosen
        val icon = "${stop.icon}-${stop.label}-${stop.isNear}-${stop.isMark}-$isChosen"
        if (getImage(icon) == null) addImage(icon, drawn(context, stop, isChosen))
        Feature.fromGeometry(Point.fromLngLat(stop.lng, stop.lat)).apply {
            addStringProperty(ID, stop.id)
            addStringProperty(ICON, icon)
            addStringProperty(TITLE, if (stop.title.length > 32) stop.title.take(30).trimEnd() + "…" else stop.title)
            addNumberProperty(ORDER, if (isChosen) 1 else 0)
        }
    }
    val source = getSourceAs<GeoJsonSource>(STOPS) ?: GeoJsonSource(STOPS).also {
        addSource(it)
        addLayer(
            SymbolLayer(STOPS, STOPS).withProperties(
                iconImage(get(ICON)), iconAllowOverlap(true), symbolSortKey(get(ORDER)),
                // The title, where there is room for it.
                textField(get(TITLE)), textOptional(true), textFont(arrayOf("Noto Sans Regular")), textSize(12f), textMaxWidth(9f),
                textAnchor(Property.TEXT_ANCHOR_TOP), textOffset(arrayOf(0f, 1.7f)),
                textColor(Palette.Ink.toArgb()), textHaloColor(Color.White.toArgb()), textHaloWidth(1.5f),
            ),
        )
    }
    source.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** A round stop: orange when you chose it, white with a broken line when only the town is known. */
private fun drawn(context: Context, stop: MapStop, isChosen: Boolean): Bitmap {
    val dp = context.resources.displayMetrics.density
    val size = (if (isChosen) 44 else 32) * dp
    val bitmap = createBitmap(size.toInt(), size.toInt())
    val canvas = Canvas(bitmap)
    val radius = size / 2 - 2 * dp
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val color = (if (isChosen) Palette.Stop else if (stop.isMark) Palette.Ink else Palette.Action).toArgb()
    paint.color = if (stop.isNear) Color.White.toArgb() else color
    canvas.drawCircle(size / 2, size / 2, radius, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2 * dp
    paint.color = if (stop.isNear) color else Color.White.toArgb()
    if (stop.isNear) paint.pathEffect = DashPathEffect(floatArrayOf(4 * dp, 3 * dp), 0f)
    canvas.drawCircle(size / 2, size / 2, radius, paint)
    val ink = (if (stop.isNear || isChosen) Palette.Ink else Color.White).toArgb()
    val icon = stop.icon
    if (icon != null) {
        ContextCompat.getDrawable(context, icon)?.mutate()?.apply {
            val edge = (size * 0.26f).toInt()
            setBounds(edge, edge, size.toInt() - edge, size.toInt() - edge)
            setTint(ink)
            draw(canvas)
        }
    } else {
        val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = ink
            textAlign = Paint.Align.CENTER
            textSize = size * 0.42f
            isFakeBoldText = true
        }
        canvas.drawText(stop.label, size / 2, size / 2 - (words.ascent() + words.descent()) / 2, words)
    }
    return bitmap
}

/** The map is a view of its own, which has to be told when T is on the screen. */
@Composable
private fun rememberMapView(): MapView {
    val context = LocalContext.current
    val view = remember {
        MapLibre.getInstance(context.applicationContext)
        // Drawn like any other view, so that it moves along when the screen slides away.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply { onCreate(null) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle) {
        var state = Lifecycle.State.CREATED
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> return@LifecycleEventObserver
            }
            state = event.targetState
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (state == Lifecycle.State.RESUMED) view.onPause()
            if (state.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }
    return view
}
