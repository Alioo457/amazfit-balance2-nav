package id.amazfit.navcompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.LruCache
import org.osmdroid.util.GeoPoint
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.*

object NavMapRenderer {

    private const val WIDTH = 360
    private const val HEIGHT = 360
    private const val TILE_SIZE = 256
    private const val USER_AGENT = "AmazfitNav/3.1 (+https://github.com/just-era/amazfit-balance2-nav)"

    @Volatile private var cacheDir: File? = null
    private val tileCache = object : LruCache<String, Bitmap>(72) {}
    private val cancelDownload = AtomicBoolean(false)
    private val networkPermits = Semaphore(6, true)
    private val osmBlockedUntilMs = AtomicLong(0L)
    // CARTO returned HTTP 200 with this 256x256 PNG in place of a map.
    // Invalidate only that placeholder as old shared cache entries are read.
    private const val CARTO_NOTICE_SHA256 =
        "69be4aecf9f814ba45d585801a5aa41e79b16fc88eafec5b1954a9f06a69e6be"
    private val loadedTilesCount = AtomicInteger(0)
    @Volatile private var lastFetchError: String = ""

    fun init(context: Context) {
        val dir = File(context.filesDir, "offline_tiles")
        if (!dir.exists()) dir.mkdirs()
        cacheDir = dir
    }

    fun getLoadedTileCount(): Int = loadedTilesCount.get()

    fun getLastFetchError(): String = lastFetchError

    private fun isValidImage(bytes: ByteArray?): Boolean {
        if (bytes == null || bytes.size < 100) return false
        val isPng = bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        val isJpeg = bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        if (isPng && bytes.size == 2049) {
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            if (java.math.BigInteger(1, hash).toString(16) == CARTO_NOTICE_SHA256) return false
        }
        return isPng || isJpeg
    }

    fun createDarkMapColorFilter(): ColorMatrixColorFilter {
        val invert = ColorMatrix(
            floatArrayOf(
                -0.88f, 0f, 0f, 0f, 235f,
                0f, -0.88f, 0f, 0f, 240f,
                0f, 0f, -0.85f, 0f, 248f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val hueShift = ColorMatrix(
            floatArrayOf(
                0.78f, 0.14f, 0.08f, 0f, -12f,
                0.08f, 0.84f, 0.08f, 0f, -6f,
                0.08f, 0.14f, 0.90f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        invert.postConcat(hueShift)
        return ColorMatrixColorFilter(invert)
    }

    private fun latLonToWorldPx(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val n = (1 shl zoom).toDouble()
        val x = (lon + 180.0) / 360.0 * n * TILE_SIZE
        val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n * TILE_SIZE
        return x to y
    }

    fun latLonToTile(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val (wx, wy) = latLonToWorldPx(lat, lon, zoom)
        return floor(wx / TILE_SIZE).toInt() to floor(wy / TILE_SIZE).toInt()
    }

    private fun tileDiskFile(z: Int, x: Int, y: Int): File? {
        val root = cacheDir ?: return null
        return File(root, "$z/$x/$y.png")
    }

    private fun fetchTileFromUrl(urlStr: String, isPrimaryOsm: Boolean): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "image/png,image/jpeg,image/*;q=0.9,*/*;q=0.8")
                connectTimeout = 4500
                readTimeout = 6000
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val bytes = conn.inputStream.use { it.readBytes() }
                if (isValidImage(bytes)) {
                    lastFetchError = ""
                    bytes
                } else {
                    lastFetchError = localized("Invalid image (${bytes.size}B)", "无效图片（${bytes.size} 字节）")
                    null
                }
            } else {
                lastFetchError = "HTTP $code"
                if (isPrimaryOsm && (code == 403 || code == 429 || code == 418)) {
                    osmBlockedUntilMs.set(System.currentTimeMillis() + 5 * 60_000L)
                }
                null
            }
        } catch (e: Exception) {
            if (isPrimaryOsm && (e is java.net.SocketTimeoutException || e is java.net.UnknownHostException)) {
                osmBlockedUntilMs.set(System.currentTimeMillis() + 60_000L)
            }
            lastFetchError = e.javaClass.simpleName + ": " + (e.message?.take(40) ?: "")
            null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Reads tile bytes from persistent disk cache first; if missing, fetches from available providers and caches on disk.
     * Shared directly in-process by BOTH the phone map (SharedTileModuleProvider) and the Watch map renderer!
     */
    fun getOrFetchTileBytes(z: Int, x: Int, y: Int, allowNetwork: Boolean = true): ByteArray? {
        val maxTile = 1 shl z
        if (y < 0 || y >= maxTile) return null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile

        val file = tileDiskFile(z, wrappedX, y)
        if (file != null && file.exists() && file.length() > 100) {
            try {
                val cached = file.readBytes()
                if (isValidImage(cached)) {
                    loadedTilesCount.incrementAndGet()
                    return cached
                }
                file.delete()
            } catch (_: Exception) {
            }
        }

        if (!allowNetwork) return null

        val now = System.currentTimeMillis()
        val candidates = mutableListOf<Pair<String, Boolean>>()
        if (now >= osmBlockedUntilMs.get()) {
            candidates.add("https://tile.openstreetmap.org/$z/$wrappedX/$y.png" to true)
        }
        candidates.add("https://tile.openstreetmap.de/$z/$wrappedX/$y.png" to false)
        candidates.add("https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$z/$y/$wrappedX" to false)

        var acquired = false
        return try {
            networkPermits.acquire()
            acquired = true
            for ((urlStr, isOsm) in candidates) {
                // Queued requests may have acquired their permit after a timeout.
                if (isOsm && System.currentTimeMillis() < osmBlockedUntilMs.get()) continue
                val bytes = fetchTileFromUrl(urlStr, isOsm)
                if (bytes != null) {
                    if (file != null) {
                        try {
                            file.parentFile?.mkdirs()
                            // Phone and watch may read this tile while another worker saves it.
                            val tmp = File.createTempFile("tile-", ".tmp", file.parentFile)
                            try {
                                tmp.writeBytes(bytes)
                                tmp.renameTo(file)
                            } finally {
                                tmp.delete()
                            }
                        } catch (_: Exception) {
                        }
                    }
                    loadedTilesCount.incrementAndGet()
                    return bytes
                }
            }
            null
        } catch (e: Exception) {
            lastFetchError = e.javaClass.simpleName
            null
        } finally {
            if (acquired) networkPermits.release()
        }
    }

    data class Tile(val z: Int, val x: Int, val y: Int)

    internal fun loadTile(tile: Tile): Boolean =
        fetchTileBitmap(tile.z, tile.x, tile.y, allowNetwork = true) != null

    private fun fetchTileBitmap(z: Int, x: Int, y: Int, allowNetwork: Boolean): Bitmap? {
        val maxTile = 1 shl z
        if (y < 0 || y >= maxTile) return null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile
        val key = "$z/$wrappedX/$y"

        synchronized(tileCache) {
            tileCache.get(key)?.let { return it }
        }

        val bytes = getOrFetchTileBytes(z, wrappedX, y, allowNetwork = allowNetwork) ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        synchronized(tileCache) { tileCache.put(key, bmp) }
        return bmp
    }

    /**
     * Downloads offline map tiles for a radius around a center point (zooms 14..16)
     * or along a route geometry (zooms 15..16).
     */
    fun downloadOfflineArea(
        center: GeoPoint,
        radiusKm: Double = 3.5,
        zooms: List<Int> = listOf(14, 15, 16),
        onProgress: (done: Int, total: Int) -> Unit
    ): Pair<Int, Int> {
        cancelDownload.set(false)
        val latDelta = radiusKm / 111.0
        val lonDelta = radiusKm / (111.0 * cos(Math.toRadians(center.latitude)).coerceAtLeast(0.2))
        val tiles = LinkedHashSet<Triple<Int, Int, Int>>()

        for (z in zooms) {
            val (xMin, yMax) = latLonToTile(center.latitude - latDelta, center.longitude - lonDelta, z)
            val (xMax, yMin) = latLonToTile(center.latitude + latDelta, center.longitude + lonDelta, z)
            for (tx in min(xMin, xMax)..max(xMin, xMax)) {
                for (ty in min(yMin, yMax)..max(yMin, yMax)) {
                    tiles.add(Triple(z, tx, ty))
                }
            }
        }
        return downloadTileSet(tiles.toList(), onProgress)
    }

    fun downloadOfflineRoute(
        route: List<GeoPoint>,
        zooms: List<Int> = listOf(15, 16),
        onProgress: (done: Int, total: Int) -> Unit
    ): Pair<Int, Int> {
        cancelDownload.set(false)
        val tiles = LinkedHashSet<Triple<Int, Int, Int>>()
        val step = max(1, route.size / 120)
        for (i in route.indices step step) {
            val pt = route[i]
            for (z in zooms) {
                val (cx, cy) = latLonToTile(pt.latitude, pt.longitude, z)
                for (dx in -1..1) {
                    for (dy in -1..1) {
                        tiles.add(Triple(z, cx + dx, cy + dy))
                    }
                }
            }
        }
        return downloadTileSet(tiles.toList().take(320), onProgress)
    }

    private fun downloadTileSet(
        tiles: List<Triple<Int, Int, Int>>,
        onProgress: (done: Int, total: Int) -> Unit
    ): Pair<Int, Int> {
        val total = tiles.size
        var done = 0
        var ok = 0
        onProgress(0, total)
        for ((z, x, y) in tiles) {
            if (cancelDownload.get()) break
            val file = tileDiskFile(z, x, y)
            val existed = file != null && file.exists() && file.length() > 100
            val bytes = getOrFetchTileBytes(z, x, y, allowNetwork = true)
            if (bytes != null) ok++
            done++
            onProgress(done, total)
            if (!existed) {
                // Be polite to public OSM tile servers
                try { Thread.sleep(70L) } catch (_: Exception) {}
            }
        }
        return ok to total
    }

    fun cancelOfflineDownload() {
        cancelDownload.set(true)
    }

    fun getOfflineCacheStats(): Pair<Int, Double> {
        val root = cacheDir ?: return 0 to 0.0
        var count = 0
        var bytes = 0L
        root.walkTopDown().forEach { f ->
            if (f.isFile && f.name.endsWith(".png")) {
                count++
                bytes += f.length()
            }
        }
        return count to (bytes / (1024.0 * 1024.0))
    }

    fun clearOfflineCache() {
        synchronized(tileCache) { tileCache.evictAll() }
        cacheDir?.deleteRecursively()
        cacheDir?.mkdirs()
    }

    // Downsample only on a slow Zepp link, off the UI and renderer threads.
    // Keep the original projection and field of view, including the position marker.
    fun compactMap(png: ByteArray): ByteArray {
        val source = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return png
        try {
            val scaled = Bitmap.createScaledBitmap(source, 240, 240, true)
            try {
                val out = ByteArrayOutputStream()
                return if (scaled.compress(Bitmap.CompressFormat.PNG, 100, out)) out.toByteArray() else png
            } finally {
                if (scaled !== source) scaled.recycle()
            }
        } finally {
            source.recycle()
        }
    }

    fun renderMapPng(
        userPos: GeoPoint,
        headingDeg: Double,
        route: List<GeoPoint>?,
        zoom: Int = 16,
        darkMode: Boolean = true,
        waypoints: List<RouteWaypoint>? = null,
        trailMode: Boolean = false,
        northUpLocked: Boolean = false,
        perspective3D: Boolean = true,
        missing: MutableSet<Tile>
    ): ByteArray? {
        var flatBmp: Bitmap? = null
        var outBmp: Bitmap? = null
        return try {
            val z = zoom.coerceIn(14, 18)
            val use3D = perspective3D && !northUpLocked
            val bufW = if (use3D) 540 else WIDTH
            val bufH = if (use3D) 540 else HEIGHT

            flatBmp = Bitmap.createBitmap(bufW, bufH, Bitmap.Config.ARGB_8888)
            val flatCanvas = Canvas(flatBmp)
            flatCanvas.drawColor(if (darkMode) Color.parseColor("#05080D") else Color.parseColor("#E8ECEF"))

            val cx = bufW / 2f
            val cy = if (use3D) bufH * 0.65f else bufH * 0.56f
            val (userWorldX, userWorldY) = latLonToWorldPx(userPos.latitude, userPos.longitude, z)

            val centerTileX = floor(userWorldX / TILE_SIZE).toInt()
            val centerTileY = floor(userWorldY / TILE_SIZE).toInt()
            val tileRange = if (use3D) 2 else 1

            flatCanvas.save()
            if (!northUpLocked) {
                flatCanvas.rotate(-headingDeg.toFloat(), cx, cy)
            }

            val tilePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                if (darkMode) colorFilter = createDarkMapColorFilter()
            }
            // Cache reads only. Do not hold up the position marker or route on network I/O.
            val pending = mutableListOf<Pair<Tile, Double>>()
            val clip = flatCanvas.clipBounds
            for (dx in -tileRange..tileRange) {
                for (dy in -tileRange..tileRange) {
                    val tx = centerTileX + dx
                    val ty = centerTileY + dy
                    val drawX = (tx * TILE_SIZE - userWorldX).toFloat() + cx
                    val drawY = (ty * TILE_SIZE - userWorldY).toFloat() + cy
                    if (drawX >= clip.right || drawY >= clip.bottom ||
                        drawX + TILE_SIZE < clip.left || drawY + TILE_SIZE < clip.top) continue
                    val tile = fetchTileBitmap(z, tx, ty, allowNetwork = false)
                    if (tile != null) {
                        flatCanvas.drawBitmap(tile, drawX, drawY, tilePaint)
                    } else if (ty in 0 until (1 shl z)) {
                        val distance = hypot(tx + 0.5 - userWorldX / TILE_SIZE, ty + 0.5 - userWorldY / TILE_SIZE)
                        pending.add(Tile(z, tx, ty) to distance)
                    }
                }
            }
            pending.sortedBy { it.second }.forEach { missing.add(it.first) }

            if (!route.isNullOrEmpty() && route.size >= 2) {
                val path = Path()
                var started = false
                for (pt in route) {
                    val (wx, wy) = latLonToWorldPx(pt.latitude, pt.longitude, z)
                    val sx = (wx - userWorldX).toFloat() + cx
                    val sy = (wy - userWorldY).toFloat() + cy
                    if (abs(sx - cx) > 900f || abs(sy - cy) > 900f) {
                        if (started) {
                            path.lineTo(sx, sy)
                            started = false
                        }
                        continue
                    }
                    if (!started) {
                        path.moveTo(sx, sy)
                        started = true
                    } else {
                        path.lineTo(sx, sy)
                    }
                }

                val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = if (darkMode) Color.parseColor("#002B5C") else Color.parseColor("#0B2545")
                    strokeWidth = if (use3D) 16f else 13f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = when {
                        trailMode && darkMode -> Color.parseColor("#2196F3")
                        darkMode -> Color.parseColor("#00E5FF")
                        else -> Color.parseColor("#1A73E8")
                    }
                    strokeWidth = if (use3D) 10.5f else 8.5f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                flatCanvas.drawPath(path, casingPaint)
                flatCanvas.drawPath(path, routePaint)
            }

            // Draw waypoint pins on the map (green pin with white ring)
            if (!waypoints.isNullOrEmpty()) {
                val wpRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.WHITE
                }
                val wpFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = Color.parseColor("#00E676")
                }
                for (wp in waypoints) {
                    val (wx, wy) = latLonToWorldPx(wp.location.latitude, wp.location.longitude, z)
                    val sx = (wx - userWorldX).toFloat() + cx
                    val sy = (wy - userWorldY).toFloat() + cy
                    if (sx in -20f..(bufW + 20f) && sy in -20f..(bufH + 20f)) {
                        flatCanvas.drawCircle(sx, sy, 9f, wpRing)
                        flatCanvas.drawCircle(sx, sy, 6f, wpFill)
                    }
                }
            }

            flatCanvas.restore()

            val finalCanvas: Canvas
            val puckX: Float
            val puckY: Float

            if (use3D) {
                outBmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
                finalCanvas = Canvas(outBmp)
                finalCanvas.drawColor(if (darkMode) Color.parseColor("#05080D") else Color.parseColor("#DCE6F2"))

                // 3D Perspective Trapezoid Warp (~55 deg navigation pitch)
                val srcQuad = floatArrayOf(
                    0f, 34f,
                    bufW.toFloat(), 34f,
                    bufW - 122f, bufH - 68f,
                    122f, bufH - 68f
                )
                val dstQuad = floatArrayOf(
                    0f, 0f,
                    WIDTH.toFloat(), 0f,
                    WIDTH.toFloat(), HEIGHT.toFloat(),
                    0f, HEIGHT.toFloat()
                )
                val perspMatrix = Matrix()
                perspMatrix.setPolyToPoly(srcQuad, 0, dstQuad, 0, 4)

                val warpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                finalCanvas.drawBitmap(flatBmp, perspMatrix, warpPaint)

                // Atmospheric horizon fade at top 22% so distant roads blend into dark sky
                val skyTop = if (darkMode) Color.parseColor("#E6060C16") else Color.parseColor("#CCCFDCEB")
                val skyClear = if (darkMode) Color.parseColor("#00060C16") else Color.parseColor("#00CFDCFB")
                val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, 0f, HEIGHT * 0.24f, skyTop, skyClear, Shader.TileMode.CLAMP)
                }
                finalCanvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT * 0.24f, horizonPaint)

                val mapped = floatArrayOf(cx, cy)
                perspMatrix.mapPoints(mapped)
                puckX = mapped[0]
                puckY = mapped[1]
            } else {
                outBmp = flatBmp
                flatBmp = null
                finalCanvas = flatCanvas
                puckX = cx
                puckY = cy
            }

            // Crisp 3D Navigation Puck (blue circle + white border + white directional arrow)
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (darkMode) Color.parseColor("#441A73E8") else Color.parseColor("#331A73E8")
            }
            val puckBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.parseColor("#1A73E8")
            }
            val puckRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = Color.WHITE
                strokeWidth = 3.2f
            }
            val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.WHITE
            }

            val arrow = Path().apply {
                moveTo(puckX, puckY - 10.5f)
                lineTo(puckX + 7.5f, puckY + 8f)
                lineTo(puckX, puckY + 3.5f)
                lineTo(puckX - 7.5f, puckY + 8f)
                close()
            }
            finalCanvas.drawCircle(puckX, puckY, 24f, haloPaint)
            finalCanvas.drawCircle(puckX, puckY, 15.5f, puckBg)
            finalCanvas.drawCircle(puckX, puckY, 15.5f, puckRing)
            finalCanvas.save()
            if (northUpLocked) {
                finalCanvas.rotate(headingDeg.toFloat(), puckX, puckY)
            }
            finalCanvas.drawPath(arrow, arrowPaint)
            finalCanvas.restore()

            val baos = ByteArrayOutputStream()
            outBmp.compress(Bitmap.CompressFormat.PNG, 85, baos)
            baos.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            flatBmp?.let { if (!it.isRecycled) it.recycle() }
            outBmp?.let { if (!it.isRecycled) it.recycle() }
        }
    }
}
