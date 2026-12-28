package id.amazfit.navcompanion

import android.os.Handler
import android.os.SystemClock
import org.osmdroid.util.GeoPoint
import java.util.concurrent.Executors

/** Scheduling state belongs to the UI thread. Only one PNG is rendered at a time. */
internal class WatchMapPipeline(
    private val handler: Handler,
    private val publish: (ByteArray) -> Unit
) {
    class View(
        val position: GeoPoint, val heading: Double, val route: List<GeoPoint>?,
        val waypoints: List<RouteWaypoint>?, val trail: Boolean, val zoom: Int,
        val dark: Boolean, val north: Boolean, val perspective: Boolean
    ) {
        fun sameLayer(other: View) = route === other.route && zoom == other.zoom &&
            dark == other.dark && north == other.north && perspective == other.perspective &&
            trail == other.trail && waypoints === other.waypoints
    }

    private val renderer = Executors.newSingleThreadExecutor()
    private val loaders = Executors.newFixedThreadPool(3)
    private val waiting = LinkedHashSet<NavMapRenderer.Tile>()
    private val loading = mutableSetOf<NavMapRenderer.Tile>()
    private val retryAfter = mutableMapOf<NavMapRenderer.Tile, Long>()
    private var visible = emptySet<NavMapRenderer.Tile>()
    private var latest: View? = null
    private var last: View? = null
    private var lastStart = 0L
    private var busy = false
    private var urgent = false
    private var tilesChanged = false
    private var closed = false
    private val retry = Runnable {
        if (!closed) {
            waiting.addAll(visible)
            waiting.removeAll(loading)
            fillTiles()
        }
    }
    private val draw = Runnable { renderLatest() }

    fun offer(view: View, force: Boolean) {
        if (android.os.Looper.myLooper() != handler.looper) {
            handler.post { offer(view, force) }
            return
        }
        if (closed) return
        latest = view
        urgent = urgent || force || last?.sameLayer(view) != true
        schedule()
    }

    private fun schedule() {
        if (busy || closed) return
        val view = latest ?: return
        val prev = last
        handler.removeCallbacks(draw)
        val elapsed = SystemClock.elapsedRealtime() - lastStart
        val delay = when {
            urgent || prev == null -> 0L
            view.position.distanceToAsDouble(prev.position) >= 3.0 ||
                kotlin.math.abs((view.heading - prev.heading + 540.0) % 360.0 - 180.0) >= 10.0 ->
                (1000L - elapsed).coerceAtLeast(0L)
            tilesChanged -> (1000L - elapsed).coerceAtLeast(0L)
            else -> return
        }
        handler.postDelayed(draw, delay)
    }

    private fun renderLatest() {
        val frame = latest ?: return
        if (closed || busy) return
        busy = true
        urgent = false
        tilesChanged = false
        last = frame
        lastStart = SystemClock.elapsedRealtime()
        renderer.execute {
            val missing = linkedSetOf<NavMapRenderer.Tile>()
            val png = NavMapRenderer.renderMapPng(
                frame.position, frame.heading, frame.route, frame.zoom, frame.dark,
                frame.waypoints, frame.trail, frame.north, frame.perspective, missing
            )
            handler.post {
                if (closed) return@post
                busy = false
                if (latest?.sameLayer(frame) == true) {
                    if (png != null && png.isNotEmpty()) publish(png)
                    else last = null
                    // Drop pending downloads outside the new viewport, keeping the centre first.
                    visible = missing
                    waiting.clear()
                    waiting.addAll(missing)
                    waiting.removeAll(loading)
                    retryAfter.keys.retainAll(missing)
                    fillTiles()
                }
                if (last != null || urgent) schedule()
            }
        }
    }

    private fun fillTiles() {
        val now = SystemClock.elapsedRealtime()
        while (!closed && loading.size < 3 && waiting.isNotEmpty()) {
            val tile = waiting.first()
            waiting.remove(tile)
            if ((retryAfter[tile] ?: 0L) > now) continue
            loading.add(tile)
            loaders.execute {
                val ready = runCatching { NavMapRenderer.loadTile(tile) }.getOrDefault(false)
                handler.post {
                    if (closed) return@post
                    loading.remove(tile)
                    if (tile in visible) {
                        if (ready) {
                            retryAfter.remove(tile)
                            tilesChanged = true
                            schedule()
                        } else {
                            retryAfter[tile] = SystemClock.elapsedRealtime() + 15000L
                            handler.removeCallbacks(retry)
                            handler.postDelayed(retry, 15000L)
                        }
                    }
                    fillTiles()
                }
            }
        }
    }

    fun close() {
        closed = true
        handler.removeCallbacks(retry)
        handler.removeCallbacks(draw)
        waiting.clear()
        loaders.shutdownNow()
        renderer.shutdownNow()
    }
}
