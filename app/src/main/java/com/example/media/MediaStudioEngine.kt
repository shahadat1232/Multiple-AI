package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.example.data.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

data class MediaValidationReport(
    val outputFilePath: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val fileSizeBytes: Long,
    val durationMs: Long = 0L,
    val hasAudio: Boolean = false,
    val valid: Boolean,
    val summary: String
)

data class VideoInspectionInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val bitrateBps: Long
)

class MediaStudioEngine(private val context: Context) {

    private val exportsDir: File
        get() = File(context.filesDir, "exports").apply { if (!exists()) mkdirs() }

    /**
     * Loads a real user-selected image via zero-permission Photo Picker URI,
     * crops/resizes to the target platform aspect ratio, applies a dark editorial
     * gradient scrim + headline overlay + brand mark, writes a verified PNG export,
     * and validates the resulting file on disk.
     */
    suspend fun composeAndValidateImage(
        sourceUri: Uri,
        format: ExportFormat,
        headline: String,
        subtitleBadge: String
    ): Result<MediaValidationReport> = withContext(Dispatchers.IO) {
        try {
            val rawBitmap = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to decode selected image."))

            val outW = format.width
            val outH = format.height
            val result = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)

            // Center-crop source image cleanly to fill target format
            val scale = max(outW.toFloat() / rawBitmap.width, outH.toFloat() / rawBitmap.height)
            val scaledW = (rawBitmap.width * scale).toInt()
            val scaledH = (rawBitmap.height * scale).toInt()
            val left = (outW - scaledW) / 2
            val top = (outH - scaledH) / 2
            val dstRect = Rect(left, top, left + scaledW, top + scaledH)
            canvas.drawBitmap(rawBitmap, null, dstRect, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

            // Subtle lower gradient scrim for crisp legibility
            val scrimPaint = Paint().apply {
                shader = LinearGradient(
                    0f, outH * 0.45f, 0f, outH.toFloat(),
                    Color.TRANSPARENT, Color.argb(225, 6, 7, 11),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, outH * 0.45f, outW.toFloat(), outH.toFloat(), scrimPaint)

            // Accent pill top-left
            val pad = (outW * 0.05f)
            val accentColor = when (format.targetPlatform.name) {
                "YOUTUBE" -> Color.rgb(244, 63, 94)
                else -> Color.rgb(59, 130, 246)
            }
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
            val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = outW * 0.024f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val badgeText = subtitleBadge.ifBlank { format.label }.uppercase()
            val badgeWidth = badgeTextPaint.measureText(badgeText) + pad * 0.9f
            val badgeHeight = outW * 0.055f
            canvas.drawRoundRect(
                pad, pad, pad + badgeWidth, pad + badgeHeight,
                badgeHeight / 2f, badgeHeight / 2f, badgePaint
            )
            canvas.drawText(
                badgeText,
                pad + badgeWidth * 0.18f,
                pad + badgeHeight * 0.66f,
                badgeTextPaint
            )

            // Headline text wrapped cleanly at bottom
            val safeHeadline = headline.trim()
            if (safeHeadline.isNotEmpty()) {
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = min(outW * 0.068f, 82f)
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    setShadowLayer(12f, 0f, 4f, Color.argb(180, 0, 0, 0))
                }
                val lines = wrapText(safeHeadline, textPaint, outW - pad * 2).take(3)
                val lineHeight = textPaint.textSize * 1.18f
                var y = outH - pad - (lines.size - 1) * lineHeight
                for (line in lines) {
                    canvas.drawText(line, pad, y, textPaint)
                    y += lineHeight
                }
            }

            val fileName = "fm_img_${format.name.lowercase()}_${System.currentTimeMillis()}.png"
            val outFile = File(exportsDir, fileName)
            FileOutputStream(outFile).use { fos ->
                result.compress(Bitmap.CompressFormat.PNG, 95, fos)
                fos.flush()
            }
            rawBitmap.recycle()
            result.recycle()

            val verifiedBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(outFile.absolutePath, verifiedBounds)
            val valid = outFile.exists() && outFile.length() > 1024L &&
                verifiedBounds.outWidth == outW && verifiedBounds.outHeight == outH

            Result.success(
                MediaValidationReport(
                    outputFilePath = outFile.absolutePath,
                    mimeType = "image/png",
                    width = verifiedBounds.outWidth,
                    height = verifiedBounds.outHeight,
                    fileSizeBytes = outFile.length(),
                    valid = valid,
                    summary = if (valid) {
                        "Verified PNG ${verifiedBounds.outWidth}×${verifiedBounds.outHeight} (${outFile.length() / 1024} KB)"
                    } else {
                        "Export failed integrity check"
                    }
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inspectVideo(sourceUri: Uri): Result<VideoInspectionInfo> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, sourceUri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            Result.success(VideoInspectionInfo(durationMs, width, height, hasAudio, bitrate))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Performs real on-device MP4 clip trimming via MediaExtractor + MediaMuxer
     * and validates the exported file exists with valid duration and tracks.
     */
    suspend fun trimAndValidateVideo(
        sourceUri: Uri,
        startMs: Long,
        endMs: Long
    ): Result<MediaValidationReport> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            val afd = context.contentResolver.openAssetFileDescriptor(sourceUri, "r")
                ?: return@withContext Result.failure(IllegalStateException("Unable to open selected video."))
            afd.use {
                extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }

            val outFile = File(exportsDir, "fm_vid_trim_${System.currentTimeMillis()}.mp4")
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val trackMap = mutableMapOf<Int, Int>()
            var maxBufferSize = 1024 * 1024
            var hasAudio = false

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    if (mime.startsWith("audio/")) hasAudio = true
                    extractor.selectTrack(i)
                    trackMap[i] = muxer.addTrack(format)
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        maxBufferSize = max(maxBufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                    }
                }
            }

            if (trackMap.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No compatible video or audio tracks found."))
            }

            muxer.start()
            val startUs = max(0L, startMs * 1000L)
            val endUs = max(startUs + 1_000_000L, endMs * 1000L)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val buffer = ByteBuffer.allocate(maxBufferSize)
            val info = MediaCodec.BufferInfo()
            while (true) {
                info.offset = 0
                info.size = extractor.readSampleData(buffer, 0)
                if (info.size < 0) break
                val sampleTime = extractor.sampleTime
                if (sampleTime > endUs) break
                if (sampleTime >= startUs) {
                    info.presentationTimeUs = sampleTime - startUs
                    info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    val dstTrack = trackMap[extractor.sampleTrackIndex]
                    if (dstTrack != null) {
                        muxer.writeSampleData(dstTrack, buffer, info)
                    }
                }
                extractor.advance()
            }

            muxer.stop()
            muxer.release()
            muxer = null

            val inspection = inspectVideo(Uri.fromFile(outFile)).getOrNull()
            val valid = outFile.exists() && outFile.length() > 1024L && (inspection?.durationMs ?: 0L) > 0L
            Result.success(
                MediaValidationReport(
                    outputFilePath = outFile.absolutePath,
                    mimeType = "video/mp4",
                    width = inspection?.width ?: 0,
                    height = inspection?.height ?: 0,
                    fileSizeBytes = outFile.length(),
                    durationMs = inspection?.durationMs ?: 0L,
                    hasAudio = hasAudio,
                    valid = valid,
                    summary = if (valid) {
                        "Verified MP4 ${inspection?.width}×${inspection?.height} • ${(inspection?.durationMs ?: 0L) / 1000}s • ${outFile.length() / 1024} KB"
                    } else {
                        "Trimmed video failed validation"
                    }
                )
            )
        } catch (e: Exception) {
            runCatching { muxer?.release() }
            Result.failure(e)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        for (w in words) {
            val candidate = if (current.isEmpty()) w else "$current $w"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = w
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }
}
