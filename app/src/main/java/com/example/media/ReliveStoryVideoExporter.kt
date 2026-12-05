package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.example.data.model.RoutePoint
import com.example.data.model.RunSession
import com.example.ui.components.STEPSIX_SATELLITE_STYLE_JSON
import com.example.ui.util.formatDistanceKm
import com.example.ui.util.formatDuration
import com.example.ui.util.formatInteger
import com.example.ui.util.formatPace
import com.example.ui.util.formatTimestampDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshot
import org.maplibre.android.snapshotter.MapSnapshotter
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val STORY_WIDTH = 720
private const val STORY_HEIGHT = 1280
private const val STORY_FPS = 24
private const val STORY_TOTAL_FRAMES = 144 // 6.0 seconds at 24fps
private const val STORY_ANIM_FRAMES = 114  // 4.75s route draw + 1.25s end hold
private const val STORY_BITRATE = 3_500_000
private const val STYLE_OPENFREEMAP_LIBERTY = "https://tiles.openfreemap.org/styles/liberty"

data class StoryExportResult(
    val cacheFile: File,
    val usedRealMap: Boolean,
)

private data class PreparedMapBackground(
    val mapBitmap: Bitmap?,
    val projectedPoints: List<PointF>,
)

object ReliveStoryVideoExporter {

    suspend fun exportStoryMp4(
        context: Context,
        run: RunSession,
        onProgress: (Float) -> Unit,
    ): StoryExportResult {
        onProgress(0.03f)
        val prepared = prepareMapBackground(context, run.routePoints)
        onProgress(0.18f)

        return withContext(Dispatchers.Default) {
            val storyDir = File(context.cacheDir, "stories").apply { mkdirs() }
            // Keep cache tidy by removing older temporary story files
            storyDir.listFiles()?.forEach { old ->
                if (System.currentTimeMillis() - old.lastModified() > 3600_000L) {
                    old.delete()
                }
            }
            val safeName = run.title
                .replace(Regex("[^a-zA-Z0-9_-]+"), "_")
                .trim('_')
                .ifBlank { "stepsix_lari" }
                .take(28)
            val outputFile = File(storyDir, "${safeName}_${System.currentTimeMillis()}.mp4")

            encodeStoryVideo(
                outputFile = outputFile,
                run = run,
                prepared = prepared,
                onEncodeProgress = { frac ->
                    onProgress(0.18f + frac * 0.82f)
                },
            )
            onProgress(1f)
            StoryExportResult(
                cacheFile = outputFile,
                usedRealMap = prepared.mapBitmap != null,
            )
        }
    }

    suspend fun saveToGalleryQPlus(
        context: Context,
        sourceMp4: File,
        runTitle: String,
    ): Uri? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
        val fileName = "StepSix_${runTitle.replace(Regex("[^a-zA-Z0-9_-]+"), "_").take(24)}_${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/StepSix")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null

        try {
            resolver.openOutputStream(uri)?.use { out ->
                copyFileToStream(sourceMp4, out)
            } ?: return@withContext null

            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    }

    suspend fun copyFileToUri(
        context: Context,
        sourceMp4: File,
        targetUri: Uri,
    ) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            copyFileToStream(sourceMp4, out)
        } ?: error("Gagal membuka tujuan penyimpanan video.")
    }

    private fun copyFileToStream(source: File, out: OutputStream) {
        FileInputStream(source).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
            }
            out.flush()
        }
    }

    private suspend fun prepareMapBackground(
        context: Context,
        routePoints: List<RoutePoint>,
    ): PreparedMapBackground {
        val snapshotResult = withTimeoutOrNull(6_000L) {
            captureMapLibreSnapshot(context, routePoints)
        }
        if (snapshotResult != null) {
            return snapshotResult
        }
        return PreparedMapBackground(
            mapBitmap = null,
            projectedPoints = projectFallbackPoints(routePoints),
        )
    }

    private suspend fun captureMapLibreSnapshot(
        context: Context,
        routePoints: List<RoutePoint>,
    ): PreparedMapBackground? = withContext(Dispatchers.Main) {
        MapLibre.getInstance(context.applicationContext)
        suspendCancellableCoroutine { cont ->
            var snapshotter: MapSnapshotter? = null
            try {
                val options = MapSnapshotter.Options(STORY_WIDTH, STORY_HEIGHT)
                    .withPixelRatio(1f)
                    .withStyleBuilder(Style.Builder().fromJson(STEPSIX_SATELLITE_STYLE_JSON))

                if (routePoints.size >= 2) {
                    var minLat = Double.MAX_VALUE
                    var maxLat = -Double.MAX_VALUE
                    var minLng = Double.MAX_VALUE
                    var maxLng = -Double.MAX_VALUE
                    for (p in routePoints) {
                        minLat = min(minLat, p.lat)
                        maxLat = max(maxLat, p.lat)
                        minLng = min(minLng, p.lng)
                        maxLng = max(maxLng, p.lng)
                    }
                    val latSpan = maxLat - minLat
                    val lngSpan = maxLng - minLng
                    if (latSpan > 1e-4 || lngSpan > 1e-4) {
                        // Pad extra vertically so route sits cleanly between top/bottom Story overlays
                        val padLat = max(latSpan * 0.65, 0.0025)
                        val padLng = max(lngSpan * 0.35, 0.0025)
                        val paddedBounds = LatLngBounds.from(
                            (maxLat + padLat).coerceAtMost(85.0),
                            (maxLng + padLng).coerceAtMost(180.0),
                            (minLat - padLat * 1.15).coerceAtLeast(-85.0),
                            (minLng - padLng).coerceAtLeast(-180.0),
                        )
                        options.withRegion(paddedBounds)
                    } else {
                        val center = routePoints.first()
                        options.withCameraPosition(
                            CameraPosition.Builder()
                                .target(LatLng(center.lat, center.lng))
                                .zoom(16.0)
                                .build()
                        )
                    }
                } else {
                    val centerLat = routePoints.firstOrNull()?.lat ?: -6.1754
                    val centerLng = routePoints.firstOrNull()?.lng ?: 106.8272
                    options.withCameraPosition(
                        CameraPosition.Builder()
                            .target(LatLng(centerLat, centerLng))
                            .zoom(15.2)
                            .build()
                    )
                }

                snapshotter = MapSnapshotter(context, options)
                snapshotter.start(
                    object : MapSnapshotter.SnapshotReadyCallback {
                        override fun onSnapshotReady(snapshot: MapSnapshot) {
                            val projected = routePoints.map { p ->
                                snapshot.pixelForLatLng(LatLng(p.lat, p.lng))
                            }
                            val copy = snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                            if (cont.isActive) {
                                cont.resume(
                                    PreparedMapBackground(
                                        mapBitmap = copy,
                                        projectedPoints = projected,
                                    )
                                )
                            }
                        }
                    },
                    object : MapSnapshotter.ErrorHandler {
                        override fun onError(error: String) {
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                )
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume(null)
            }

            cont.invokeOnCancellation {
                val activeSnapshotter = snapshotter
                if (activeSnapshotter != null) {
                    Handler(Looper.getMainLooper()).post {
                        try {
                            activeSnapshotter.cancel()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
        }
    }

    private fun projectFallbackPoints(routePoints: List<RoutePoint>): List<PointF> {
        if (routePoints.isEmpty()) return emptyList()
        if (routePoints.size == 1) {
            return listOf(PointF(STORY_WIDTH / 2f, STORY_HEIGHT * 0.48f))
        }
        var minLat = Double.MAX_VALUE
        var maxLat = -Double.MAX_VALUE
        var minLng = Double.MAX_VALUE
        var maxLng = -Double.MAX_VALUE
        for (p in routePoints) {
            minLat = min(minLat, p.lat)
            maxLat = max(maxLat, p.lat)
            minLng = min(minLng, p.lng)
            maxLng = max(maxLng, p.lng)
        }
        val latSpan = (maxLat - minLat).coerceAtLeast(1e-5)
        val lngSpan = (maxLng - minLng).coerceAtLeast(1e-5)

        val boxLeft = 96f
        val boxRight = STORY_WIDTH - 96f
        val boxTop = 290f
        val boxBottom = 860f
        val boxW = boxRight - boxLeft
        val boxH = boxBottom - boxTop

        val scale = min(boxW / lngSpan.toFloat(), boxH / latSpan.toFloat())
        val offsetX = boxLeft + (boxW - lngSpan.toFloat() * scale) / 2f
        val offsetY = boxTop + (boxH - latSpan.toFloat() * scale) / 2f

        return routePoints.map { p ->
            val x = offsetX + ((p.lng - minLng).toFloat() * scale)
            val y = offsetY + ((maxLat - p.lat).toFloat() * scale)
            PointF(x, y)
        }
    }

    private fun encodeStoryVideo(
        outputFile: File,
        run: RunSession,
        prepared: PreparedMapBackground,
        onEncodeProgress: (Float) -> Unit,
    ) {
        val candidateEncoders = findAvcEncoders()
        var lastError: Throwable? = null

        for (codecName in candidateEncoders) {
            if (outputFile.exists()) {
                outputFile.delete()
            }
            try {
                encodeWithCodec(
                    codecName = codecName,
                    outputFile = outputFile,
                    run = run,
                    prepared = prepared,
                    onEncodeProgress = onEncodeProgress,
                )
                if (outputFile.exists() && outputFile.length() > 0L) {
                    return
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw lastError ?: IllegalStateException("Gagal membuat video MP4 dengan encoder perangkat.")
    }

    private fun isEmulatorDevice(): Boolean {
        return (Build.FINGERPRINT.startsWith("generic", ignoreCase = true) ||
            Build.FINGERPRINT.startsWith("unknown", ignoreCase = true) ||
            Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
            Build.MODEL.contains("google_sdk", ignoreCase = true) ||
            Build.MODEL.contains("Emulator", ignoreCase = true) ||
            Build.MODEL.contains("Android SDK built for", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
            Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
            Build.HARDWARE.contains("cutf", ignoreCase = true) ||
            Build.PRODUCT.contains("sdk", ignoreCase = true) ||
            Build.PRODUCT.contains("emulator", ignoreCase = true))
    }

    private fun findAvcEncoders(): List<String?> {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { info ->
                if (!info.isEncoder) return@filter false
                if (!info.supportedTypes.any { t -> t.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) {
                    return@filter false
                }
                val caps = try {
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                } catch (_: Throwable) {
                    null
                }
                val videoCaps = caps?.videoCapabilities
                videoCaps == null || videoCaps.isSizeSupported(STORY_WIDTH, STORY_HEIGHT)
            }
        val software = list.filter {
            it.name.startsWith("c2.android.", ignoreCase = true) ||
                it.name.startsWith("OMX.google.", ignoreCase = true)
        }.map { it.name }
        val nonGoldfishHardware = list.filter {
            !it.name.contains("goldfish", ignoreCase = true) && it.name !in software
        }.map { it.name }
        // On emulators, software AVC encoders (c2.android.avc.encoder) are far more reliable with MediaMuxer
        // than virtualized codecs; on real phones, prefer hardware first with software fallback.
        val ordered = if (isEmulatorDevice()) {
            (software + nonGoldfishHardware).distinct()
        } else {
            (nonGoldfishHardware + software).distinct()
        }
        return if (ordered.isNotEmpty()) ordered else listOf(null)
    }

    private fun encodeWithCodec(
        codecName: String?,
        outputFile: File,
        run: RunSession,
        prepared: PreparedMapBackground,
        onEncodeProgress: (Float) -> Unit,
    ) {
        val format = MediaFormat.createVideoFormat(
            MediaFormat.MIMETYPE_VIDEO_AVC,
            STORY_WIDTH,
            STORY_HEIGHT,
        ).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
            setInteger(MediaFormat.KEY_BIT_RATE, STORY_BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, STORY_FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = if (codecName != null) {
            MediaCodec.createByCodecName(codecName)
        } else {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        }
        val frameBitmap = Bitmap.createBitmap(STORY_WIDTH, STORY_HEIGHT, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)
        val argbPixels = IntArray(STORY_WIDTH * STORY_HEIGHT)
        val yRowScratch = ByteArray(STORY_WIDTH)
        val uRowScratch = ByteArray(STORY_WIDTH / 2)
        val vRowScratch = ByteArray(STORY_WIDTH / 2)

        var muxer: MediaMuxer? = null
        var pendingOutputFormat: MediaFormat? = null
        var codecConfigData: ByteArray? = null
        var muxerStarted = false
        var muxerStopped = false
        var trackIndex = -1
        var encodedFrameCount = 0L
        var lastPtsUs = -1L
        val frameDurationUs = 1_000_000L / STORY_FPS

        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            val renderer = StoryFrameRenderer(run, prepared)
            val bufferInfo = MediaCodec.BufferInfo()

            fun drainEncoder(endOfStream: Boolean) {
                var tryAgainCount = 0
                while (true) {
                    val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream) break
                        tryAgainCount++
                        if (tryAgainCount > 250) break
                    } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        pendingOutputFormat = codec.outputFormat
                    } else if (outputIndex >= 0) {
                        tryAgainCount = 0
                        val encodedData = codec.getOutputBuffer(outputIndex)
                        if (encodedData != null) {
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                if (bufferInfo.size > 0 && codecConfigData == null) {
                                    val csdBytes = ByteArray(bufferInfo.size)
                                    encodedData.position(bufferInfo.offset)
                                    encodedData.get(csdBytes)
                                    codecConfigData = csdBytes
                                }
                                bufferInfo.size = 0
                            }
                            if (bufferInfo.size > 0) {
                                if (!muxerStarted) {
                                    val outFmt = pendingOutputFormat ?: codec.outputFormat
                                    if (!outFmt.containsKey("csd-0") && codecConfigData != null) {
                                        outFmt.setByteBuffer("csd-0", ByteBuffer.wrap(codecConfigData))
                                    }
                                    val newMuxer = MediaMuxer(
                                        outputFile.absolutePath,
                                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                                    )
                                    trackIndex = newMuxer.addTrack(outFmt)
                                    newMuxer.start()
                                    muxer = newMuxer
                                    muxerStarted = true
                                }
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                if (encodedData.remaining() > 0) {
                                    val safePts = max(lastPtsUs + 1L, bufferInfo.presentationTimeUs)
                                    bufferInfo.presentationTimeUs = safePts
                                    bufferInfo.flags = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                                    lastPtsUs = safePts
                                    muxer?.writeSampleData(trackIndex, encodedData, bufferInfo)
                                    encodedFrameCount++
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            break
                        }
                    }
                }
            }

            fun dequeueInputBufferWithDrain(): Int {
                var attempts = 0
                while (attempts < 300) {
                    val index = codec.dequeueInputBuffer(10_000L)
                    if (index >= 0) return index
                    drainEncoder(endOfStream = false)
                    attempts++
                }
                error("Encoder video kehabisan waktu menunggu buffer input.")
            }

            val defaultYuvByteSize = STORY_WIDTH * STORY_HEIGHT * 3 / 2

            for (frameIdx in 0 until STORY_TOTAL_FRAMES) {
                val rawProgress = (frameIdx.toFloat() / (STORY_ANIM_FRAMES - 1).toFloat()).coerceIn(0f, 1f)
                val easedProgress = easeInOutCubic(rawProgress)
                val overallProgress = frameIdx.toFloat() / (STORY_TOTAL_FRAMES - 1).toFloat()

                renderer.drawFrame(frameCanvas, easedProgress, overallProgress, frameIdx)
                frameBitmap.getPixels(argbPixels, 0, STORY_WIDTH, 0, 0, STORY_WIDTH, STORY_HEIGHT)

                val inputIndex = dequeueInputBufferWithDrain()
                val ptsUs = frameIdx * frameDurationUs
                val inputBufferCapacity = codec.getInputBuffer(inputIndex)?.capacity()
                val inputImage = codec.getInputImage(inputIndex)
                if (inputImage != null) {
                    val writtenBytes = writeArgbToYuvImage(
                        argb = argbPixels,
                        width = STORY_WIDTH,
                        height = STORY_HEIGHT,
                        image = inputImage,
                        yRowScratch = yRowScratch,
                        uRowScratch = uRowScratch,
                        vRowScratch = vRowScratch,
                    )
                    val queueSize = inputBufferCapacity ?: writtenBytes
                    codec.queueInputBuffer(inputIndex, 0, queueSize, ptsUs, 0)
                } else {
                    val inputBuffer = codec.getInputBuffer(inputIndex)
                        ?: error("Buffer input encoder tidak tersedia.")
                    writeArgbToI420Buffer(argbPixels, STORY_WIDTH, STORY_HEIGHT, inputBuffer)
                    codec.queueInputBuffer(inputIndex, 0, defaultYuvByteSize, ptsUs, 0)
                }

                drainEncoder(endOfStream = false)
                if (frameIdx % 4 == 0 || frameIdx == STORY_TOTAL_FRAMES - 1) {
                    onEncodeProgress((frameIdx + 1).toFloat() / STORY_TOTAL_FRAMES.toFloat())
                }
            }

            val eosIndex = dequeueInputBufferWithDrain()
            codec.queueInputBuffer(
                eosIndex,
                0,
                0,
                STORY_TOTAL_FRAMES * frameDurationUs,
                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
            )
            drainEncoder(endOfStream = true)

            if (encodedFrameCount == 0L || !muxerStarted) {
                error("Tidak ada frame video yang berhasil dirender.")
            }

            // Stop muxer on the happy path so any finalization failure triggers codec fallback
            val activeMuxer = muxer
            if (activeMuxer != null) {
                muxerStopped = true
                activeMuxer.stop()
            }
        } finally {
            frameBitmap.recycle()
            try {
                codec.stop()
            } catch (_: Throwable) {
            }
            try {
                codec.release()
            } catch (_: Throwable) {
            }
            val activeMuxer = muxer
            if (activeMuxer != null) {
                if (muxerStarted && !muxerStopped && encodedFrameCount > 0L) {
                    muxerStopped = true
                    try {
                        activeMuxer.stop()
                    } catch (_: Throwable) {
                    }
                }
                try {
                    activeMuxer.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun writeArgbToYuvImage(
        argb: IntArray,
        width: Int,
        height: Int,
        image: Image,
        yRowScratch: ByteArray,
        uRowScratch: ByteArray,
        vRowScratch: ByteArray,
    ): Int {
        val planes = image.planes
        val yBuffer = planes[0].buffer
        val uBuffer = planes[1].buffer
        val vBuffer = planes[2].buffer

        val yRowStride = planes[0].rowStride
        val yPixelStride = planes[0].pixelStride
        val uRowStride = planes[1].rowStride
        val uPixelStride = planes[1].pixelStride
        val vRowStride = planes[2].rowStride
        val vPixelStride = planes[2].pixelStride

        val uvWidth = width / 2
        val packedY = yPixelStride == 1
        val packedUv = uPixelStride == 1 && vPixelStride == 1

        var argbIndex = 0
        for (row in 0 until height) {
            val yRowOffset = row * yRowStride
            val isEvenRow = (row and 1) == 0
            val uvRow = row shr 1
            val uRowOffset = uvRow * uRowStride
            val vRowOffset = uvRow * vRowStride

            for (col in 0 until width) {
                val pixel = argb[argbIndex++]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF

                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte()
                if (packedY) {
                    yRowScratch[col] = y
                } else {
                    yBuffer.put(yRowOffset + col * yPixelStride, y)
                }

                if (isEvenRow && (col and 1) == 0) {
                    val uvCol = col shr 1
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    if (packedUv) {
                        uRowScratch[uvCol] = u
                        vRowScratch[uvCol] = v
                    } else {
                        uBuffer.put(uRowOffset + uvCol * uPixelStride, u)
                        vBuffer.put(vRowOffset + uvCol * vPixelStride, v)
                    }
                }
            }

            if (packedY) {
                yBuffer.position(yRowOffset)
                yBuffer.put(yRowScratch, 0, width)
            }
            if (isEvenRow && packedUv) {
                uBuffer.position(uRowOffset)
                uBuffer.put(uRowScratch, 0, uvWidth)
                vBuffer.position(vRowOffset)
                vBuffer.put(vRowScratch, 0, uvWidth)
            }
        }

        val yBytes = yRowStride * height
        val uvHeight = height / 2
        return if (uPixelStride == 1) {
            yBytes + uRowStride * uvHeight + vRowStride * uvHeight
        } else {
            yBytes + uRowStride * uvHeight
        }
    }

    private fun writeArgbToI420Buffer(
        argb: IntArray,
        width: Int,
        height: Int,
        buffer: ByteBuffer,
    ) {
        buffer.clear()
        val ySize = width * height
        val uvSize = ySize / 4
        var yPos = 0
        var uPos = ySize
        var vPos = ySize + uvSize

        var argbIndex = 0
        for (row in 0 until height) {
            val isEvenRow = (row and 1) == 0
            for (col in 0 until width) {
                val pixel = argb[argbIndex++]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF

                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                buffer.put(yPos++, y.toByte())

                if (isEvenRow && (col and 1) == 0) {
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    buffer.put(uPos++, u.toByte())
                    buffer.put(vPos++, v.toByte())
                }
            }
        }
    }

    private fun easeInOutCubic(t: Float): Float {
        return if (t < 0.5f) {
            4f * t * t * t
        } else {
            val f = -2f * t + 2f
            1f - (f * f * f) / 2f
        }
    }
}

private class StoryFrameRenderer(
    private val run: RunSession,
    private val prepared: PreparedMapBackground,
) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(38, 0, 229, 163)
        strokeWidth = 1.5f
        style = Paint.Style.STROKE
    }
    private val topScrimPaint = Paint().apply {
        shader = LinearGradient(
            0f, 0f, 0f, 320f,
            intArrayOf(Color.argb(235, 7, 13, 18), Color.argb(175, 7, 13, 18), Color.TRANSPARENT),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    private val bottomScrimPaint = Paint().apply {
        shader = LinearGradient(
            0f, 760f, 0f, STORY_HEIGHT.toFloat(),
            intArrayOf(Color.TRANSPARENT, Color.argb(200, 7, 13, 18), Color.argb(248, 7, 13, 18)),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(175, 226, 232, 240)
        strokeWidth = 6f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = DashPathEffect(floatArrayOf(12f, 12f), 0f)
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 0, 229, 163)
        strokeWidth = 24f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(7, 28, 23)
        strokeWidth = 14f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 229, 163)
        strokeWidth = 9f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val startFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 229, 163)
    }
    private val whiteRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val headHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 255, 107, 74)
    }
    private val headFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 107, 74)
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 12, 22, 28)
    }
    private val pillAccentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 0, 229, 163)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(226, 13, 23, 29)
    }
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 0, 229, 163)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 44f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(176, 196, 204)
        textSize = 24f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 229, 163)
        textSize = 20f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        letterSpacing = 0.08f
    }
    private val statLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(148, 170, 180)
        textSize = 20f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        letterSpacing = 0.06f
    }
    private val statValuePrimaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 229, 163)
        textSize = 52f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val statValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 42f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val livePillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 24f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private val ghostPath = Path().apply {
        val pts = prepared.projectedPoints
        if (pts.isNotEmpty()) {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size) {
                lineTo(pts[i].x, pts[i].y)
            }
        }
    }

    private val activePath = Path()

    fun drawFrame(
        canvas: Canvas,
        routeProgress: Float,
        overallProgress: Float,
        frameIndex: Int,
    ) {
        // 1. Draw Background (Real MapLibre Snapshot or Dark Topographic Fallback) with subtle zoom-in
        val zoom = 1.0f + overallProgress * 0.06f
        canvas.save()
        canvas.scale(zoom, zoom, STORY_WIDTH / 2f, STORY_HEIGHT * 0.45f)

        val bmp = prepared.mapBitmap
        if (bmp != null) {
            canvas.drawBitmap(
                bmp,
                null,
                RectF(0f, 0f, STORY_WIDTH.toFloat(), STORY_HEIGHT.toFloat()),
                bgPaint,
            )
        } else {
            canvas.drawColor(Color.rgb(11, 17, 21))
            drawFallbackGrid(canvas)
        }

        // 2. Draw Route Paths locked to map coordinates
        val pts = prepared.projectedPoints
        if (pts.size >= 2) {
            canvas.drawPath(ghostPath, ghostPaint)

            val exactIdx = routeProgress.coerceIn(0f, 1f) * (pts.size - 1)
            val idx = exactIdx.toInt().coerceIn(0, pts.lastIndex - 1)
            val frac = exactIdx - idx
            val p0 = pts[idx]
            val p1 = pts[idx + 1]
            val headX = p0.x + (p1.x - p0.x) * frac
            val headY = p0.y + (p1.y - p0.y) * frac

            activePath.reset()
            activePath.moveTo(pts[0].x, pts[0].y)
            for (i in 1..idx) {
                activePath.lineTo(pts[i].x, pts[i].y)
            }
            activePath.lineTo(headX, headY)

            canvas.drawPath(activePath, glowPaint)
            canvas.drawPath(activePath, casingPaint)
            canvas.drawPath(activePath, trailPaint)

            // Start marker
            canvas.drawCircle(pts[0].x, pts[0].y, 10f, startFillPaint)
            canvas.drawCircle(pts[0].x, pts[0].y, 10f, whiteRingPaint)

            // Pulsing runner head beacon
            val pulse = 20f + sin(frameIndex * 0.35f) * 6f
            canvas.drawCircle(headX, headY, pulse, headHaloPaint)
            canvas.drawCircle(headX, headY, 12f, headFillPaint)
            canvas.drawCircle(headX, headY, 12f, whiteRingPaint)
        } else if (pts.size == 1) {
            val pulse = 20f + sin(frameIndex * 0.35f) * 6f
            canvas.drawCircle(pts[0].x, pts[0].y, pulse, headHaloPaint)
            canvas.drawCircle(pts[0].x, pts[0].y, 12f, headFillPaint)
            canvas.drawCircle(pts[0].x, pts[0].y, 12f, whiteRingPaint)
        }

        canvas.restore()

        // 3. Top & Bottom Scrims for Story Legibility
        canvas.drawRect(0f, 0f, STORY_WIDTH.toFloat(), 320f, topScrimPaint)
        canvas.drawRect(0f, 760f, STORY_WIDTH.toFloat(), STORY_HEIGHT.toFloat(), bottomScrimPaint)

        // 4. Top Story Branding + Run Title
        val badgeRect = RectF(44f, 64f, 368f, 110f)
        canvas.drawRoundRect(badgeRect, 24f, 24f, pillBgPaint)
        canvas.drawRoundRect(badgeRect, 24f, 24f, pillAccentPaint)
        canvas.drawText("STEPSIX • RELIVE STORY", 68f, 95f, badgeTextPaint)

        val safeTitle = run.title.ifBlank { "Lari StepSix" }.let {
            if (it.length > 26) it.take(25) + "…" else it
        }
        canvas.drawText(safeTitle, 44f, 168f, titlePaint)
        canvas.drawText(formatTimestampDate(run.createdAtMillis), 44f, 206f, subtitlePaint)

        // 5. Animated Telemetry Snapshot for Bottom Story Card
        val animDistance = run.distanceMeters * routeProgress
        val animDuration = (run.durationSeconds * routeProgress).roundToInt().toLong()
        val liveSpeedKmh = if (run.routePoints.size >= 2) {
            val idx = (routeProgress * (run.routePoints.size - 1))
                .roundToInt()
                .coerceIn(0, run.routePoints.lastIndex)
            run.routePoints[idx].speedMps * 3.6
        } else 0.0

        // Speed / Progress Pill above bottom card
        if (run.routePoints.size >= 2) {
            val speedText = String.format(Locale.US, "%.1f km/j • %d%%", liveSpeedKmh, (routeProgress * 100).roundToInt())
            val pillW = livePillTextPaint.measureText(speedText) + 44f
            val speedRect = RectF(44f, 882f, 44f + pillW, 932f)
            canvas.drawRoundRect(speedRect, 25f, 25f, pillBgPaint)
            canvas.drawRoundRect(speedRect, 25f, 25f, pillAccentPaint)
            canvas.drawText(speedText, 66f, 916f, livePillTextPaint)
        }

        // Bottom Story Summary Card
        val cardRect = RectF(36f, 952f, STORY_WIDTH - 36f, STORY_HEIGHT - 56f)
        canvas.drawRoundRect(cardRect, 34f, 34f, cardBgPaint)
        canvas.drawRoundRect(cardRect, 34f, 34f, cardBorderPaint)

        // Left Column: Primary Distance
        canvas.drawText("JARAK TEMPUH", 70f, 1004f, statLabelPaint)
        canvas.drawText("${formatDistanceKm(animDistance)} km", 70f, 1064f, statValuePrimaryPaint)

        // Right Column: Duration
        canvas.drawText("DURASI", 418f, 1004f, statLabelPaint)
        canvas.drawText(formatDuration(animDuration), 418f, 1064f, statValuePaint)

        // Second Row: Pace, Elevation, Steps
        canvas.drawText("PACE RATA2", 70f, 1134f, statLabelPaint)
        canvas.drawText("${formatPace(run.avgPaceSecPerKm)} /km", 70f, 1184f, statValuePaint)

        canvas.drawText("ELEVASI (+)", 338f, 1134f, statLabelPaint)
        canvas.drawText("${run.elevationGainMeters.roundToInt()}m", 338f, 1184f, statValuePaint)

        canvas.drawText("LANGKAH", 522f, 1134f, statLabelPaint)
        canvas.drawText(formatInteger((run.steps * routeProgress).toLong()), 522f, 1184f, statValuePaint)
    }

    private fun drawFallbackGrid(canvas: Canvas) {
        val step = 64f
        var x = 0f
        while (x <= STORY_WIDTH) {
            canvas.drawLine(x, 0f, x, STORY_HEIGHT.toFloat(), gridPaint)
            x += step
        }
        var y = 0f
        while (y <= STORY_HEIGHT) {
            canvas.drawLine(0f, y, STORY_WIDTH.toFloat(), y, gridPaint)
            y += step
        }
    }
}
