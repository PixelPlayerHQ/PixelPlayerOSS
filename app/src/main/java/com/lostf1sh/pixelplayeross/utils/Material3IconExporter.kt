package com.lostf1sh.pixelplayeross.utils

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Environment
import android.os.Parcelable
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.DrawableCompat
import com.lostf1sh.pixelplayeross.R
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize

const val DEFAULT_ICON_EXPORT_SIZE_PX = 1024
const val DEFAULT_ICON_INSET_FRACTION = 0.19f
const val ROUNDED_ICON_CORNER_FRACTION = 0.24f
const val ICON_EXPORT_GALLERY_SUBFOLDER = "PixelPlayerOSS"
private const val ICON_EXPORT_CACHE_DIRECTORY = "icon_export"
internal const val SHARE_CACHE_MAX_AGE_MS = 24L * 60L * 60L * 1000L
internal const val SHARE_CACHE_MAX_FILES = 10

enum class IconExportShape(val fileSlug: String) {
    SQUARE("square"),
    ROUNDED("rounded"),
    CIRCLE("circle"),
}

enum class IconExportPalette(val fileSlug: String) {
    PRIMARY_CONTAINER("primary_container"),
    PRIMARY("primary"),
    SECONDARY_CONTAINER("secondary"),
    TERTIARY_CONTAINER("tertiary"),
    MONOCHROME_SURFACE("surface"),
}

data class IconColorPair(
    val background: Color,
    val foreground: Color,
)

data class GlyphBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

@Parcelize
data class IconExportSpec(
    val sizePx: Int = DEFAULT_ICON_EXPORT_SIZE_PX,
    val shape: IconExportShape = IconExportShape.SQUARE,
    val backgroundArgb: Int,
    val foregroundArgb: Int,
    val insetFraction: Float = DEFAULT_ICON_INSET_FRACTION,
) : Parcelable

/**
 * Resolves opaque Material 3 background and foreground colors from [colorScheme].
 * Any translucent role (such as a semi-transparent container in custom themes) is composited
 * over [ColorScheme.surface] so exported PNGs render cleanly on any launcher wallpaper.
 */
fun resolveIconColors(
    colorScheme: ColorScheme,
    palette: IconExportPalette,
): IconColorPair {
    val surfaceOpaque = colorScheme.surface.copy(alpha = 1f)
    val (rawBackground, rawForeground) = when (palette) {
        IconExportPalette.PRIMARY_CONTAINER ->
            colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        IconExportPalette.PRIMARY ->
            colorScheme.primary to colorScheme.onPrimary
        IconExportPalette.SECONDARY_CONTAINER ->
            colorScheme.secondaryContainer to colorScheme.onSecondaryContainer
        IconExportPalette.TERTIARY_CONTAINER ->
            colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer
        IconExportPalette.MONOCHROME_SURFACE ->
            colorScheme.surfaceContainerHighest to colorScheme.primary
    }

    val background = if (rawBackground.alpha < 1f) {
        rawBackground.compositeOver(surfaceOpaque)
    } else {
        rawBackground
    }
    val foreground = if (rawForeground.alpha < 1f) {
        rawForeground.compositeOver(background)
    } else {
        rawForeground
    }
    return IconColorPair(background = background, foreground = foreground)
}

/**
 * Calculates centered integer bounds for the monochrome vector glyph inside a [sizePx] square.
 */
fun calculateGlyphBounds(
    sizePx: Int,
    insetFraction: Float = DEFAULT_ICON_INSET_FRACTION,
): GlyphBounds {
    require(sizePx > 0) { "Icon export size must be positive: $sizePx" }
    val clampedInset = insetFraction.coerceIn(0f, 0.45f)
    val insetPx = (sizePx * clampedInset).roundToInt().coerceIn(0, (sizePx - 1) / 2)
    return GlyphBounds(
        left = insetPx,
        top = insetPx,
        right = sizePx - insetPx,
        bottom = sizePx - insetPx,
    )
}

/**
 * Returns the corner radius in pixels for [shape] at [sizePx].
 */
fun calculateCornerRadiusPx(
    sizePx: Int,
    shape: IconExportShape,
): Float {
    require(sizePx > 0) { "Icon export size must be positive: $sizePx" }
    return when (shape) {
        IconExportShape.SQUARE -> 0f
        IconExportShape.ROUNDED -> sizePx * ROUNDED_ICON_CORNER_FRACTION
        IconExportShape.CIRCLE -> sizePx / 2f
    }
}

/**
 * Builds a deterministic, filesystem-safe PNG filename for an exported icon.
 */
fun buildIconExportFileName(
    shape: IconExportShape,
    palette: IconExportPalette,
    timestampMs: Long = System.currentTimeMillis(),
): String {
    val formatter = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    val stamp = formatter.format(Date(timestampMs))
    return "pixelplayer_icon_${palette.fileSlug}_${shape.fileSlug}_$stamp.png"
}

/**
 * Renders the Material 3 themed app icon into an [ARGB_8888] [Bitmap] at [IconExportSpec.sizePx].
 * Caller is responsible for recycling the returned bitmap when finished.
 */
fun renderMaterial3IconBitmap(
    context: Context,
    spec: IconExportSpec,
    @DrawableRes drawableRes: Int = R.drawable.pixelplayer_base_monochrome,
): Bitmap {
    require(spec.sizePx > 0) { "Icon export size must be positive: ${spec.sizePx}" }

    val drawable = ContextCompat.getDrawable(context, drawableRes)?.mutate()
        ?: throw IOException("Unable to load app icon drawable")

    val bitmap = Bitmap.createBitmap(spec.sizePx, spec.sizePx, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        val sizeF = spec.sizePx.toFloat()
        val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = spec.backgroundArgb
        }

        when (spec.shape) {
            IconExportShape.SQUARE -> {
                canvas.drawRect(0f, 0f, sizeF, sizeF, backgroundPaint)
            }
            IconExportShape.ROUNDED -> {
                val radius = calculateCornerRadiusPx(spec.sizePx, IconExportShape.ROUNDED)
                canvas.drawRoundRect(0f, 0f, sizeF, sizeF, radius, radius, backgroundPaint)
            }
            IconExportShape.CIRCLE -> {
                val radius = calculateCornerRadiusPx(spec.sizePx, IconExportShape.CIRCLE)
                canvas.drawCircle(radius, radius, radius, backgroundPaint)
            }
        }

        val wrappedDrawable = DrawableCompat.wrap(drawable)
        DrawableCompat.setTintMode(wrappedDrawable, PorterDuff.Mode.SRC_IN)
        DrawableCompat.setTint(wrappedDrawable, spec.foregroundArgb)

        val bounds = calculateGlyphBounds(spec.sizePx, spec.insetFraction)
        wrappedDrawable.setBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
        wrappedDrawable.draw(canvas)

        return bitmap
    } catch (t: Throwable) {
        bitmap.recycle()
        throw t
    }
}

/**
 * Exports the Material 3 icon PNG directly into Pictures/PixelPlayerOSS via MediaStore.
 * On Android 10+ (minSdk 30), inserting app-owned media requires no storage permissions.
 */
suspend fun saveMaterial3IconToGallery(
    context: Context,
    spec: IconExportSpec,
    fileName: String,
): Result<Uri> = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$ICON_EXPORT_GALLERY_SUBFOLDER"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create image entry in gallery")

        try {
            val bitmap = renderMaterial3IconBitmap(context, spec)
            try {
                val outputStream = resolver.openOutputStream(itemUri)
                    ?: throw IOException("Unable to open gallery output stream")
                outputStream.use { stream ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        "PNG encoding failed"
                    }
                }
            } finally {
                bitmap.recycle()
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(itemUri, publishValues, null, null)
            itemUri
        } catch (t: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw t
        }
    }
}

/**
 * Exports the Material 3 icon PNG to a user-selected [uri] (e.g. from CreateDocument).
 * Removes the newly created document if rendering or writing fails so no empty/partial file remains.
 */
suspend fun saveMaterial3IconToUri(
    context: Context,
    uri: Uri,
    spec: IconExportSpec,
): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        try {
            val bitmap = renderMaterial3IconBitmap(context, spec)
            try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IOException("Unable to open selected file")
                outputStream.use { stream ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        "PNG encoding failed"
                    }
                }
            } finally {
                bitmap.recycle()
            }
        } catch (t: Throwable) {
            deleteDocumentQuietly(context, uri)
            throw t
        }
    }
}

/**
 * Best-effort deletion of a newly created SAF document or content URI after a failed/aborted write.
 */
internal fun deleteDocumentQuietly(
    context: Context,
    uri: Uri,
) {
    val resolver = context.contentResolver
    val deletedViaDocuments = runCatching {
        DocumentsContract.isDocumentUri(context, uri) &&
            DocumentsContract.deleteDocument(resolver, uri)
    }.getOrDefault(false)
    if (!deletedViaDocuments) {
        runCatching { resolver.delete(uri, null, null) }
    }
}

/**
 * Builds a unique filename for a shared icon cache entry so consecutive shares never overwrite
 * an earlier URI still held by a receiving app.
 */
internal fun buildShareIconFileName(
    timestampMs: Long = System.currentTimeMillis(),
    uniqueToken: String = UUID.randomUUID().toString().replace("-", "").take(12),
): String {
    val sanitizedToken = uniqueToken
        .lowercase(Locale.US)
        .filter { it in 'a'..'z' || it in '0'..'9' }
        .ifEmpty { "0" }
    return "pixelplayer_m3_icon_${timestampMs}_$sanitizedToken.png"
}

/**
 * Removes expired or excess cached share files while leaving [excludeFile] untouched.
 */
internal fun pruneExpiredShareCacheFiles(
    directory: File,
    nowMs: Long = System.currentTimeMillis(),
    maxAgeMs: Long = SHARE_CACHE_MAX_AGE_MS,
    maxRetainedFiles: Int = SHARE_CACHE_MAX_FILES,
    excludeFile: File? = null,
) {
    val files = directory.listFiles()?.filter { it.isFile } ?: return
    val excludedPath = excludeFile?.let { runCatching { it.canonicalPath }.getOrNull() }
    val kept = mutableListOf<File>()

    for (file in files) {
        if (excludedPath != null && runCatching { file.canonicalPath }.getOrNull() == excludedPath) {
            continue
        }
        val ageMs = nowMs - file.lastModified()
        if (ageMs >= maxAgeMs) {
            runCatching { file.delete() }
        } else {
            kept += file
        }
    }

    val allowedOtherFiles = (maxRetainedFiles - if (excludeFile != null) 1 else 0).coerceAtLeast(0)
    if (kept.size > allowedOtherFiles) {
        kept.sortBy { it.lastModified() }
        val toRemove = kept.size - allowedOtherFiles
        for (i in 0 until toRemove) {
            runCatching { kept[i].delete() }
        }
    }
}

/**
 * Renders the Material 3 icon to a unique cache file, prunes older cache files, and opens the
 * Android share sheet.
 */
suspend fun shareMaterial3Icon(
    context: Context,
    spec: IconExportSpec,
    chooserTitle: String,
): Result<Unit> = runCatching {
    val (file, uri) = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, ICON_EXPORT_CACHE_DIRECTORY).apply { mkdirs() }
        val shareFile = File(directory, buildShareIconFileName())
        val bitmap = renderMaterial3IconBitmap(context, spec)
        try {
            shareFile.outputStream().use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "PNG encoding failed"
                }
            }
        } catch (t: Throwable) {
            runCatching { shareFile.delete() }
            throw t
        } finally {
            bitmap.recycle()
        }
        pruneExpiredShareCacheFiles(directory = directory, excludeFile = shareFile)
        val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", shareFile)
        shareFile to shareUri
    }

    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(sendIntent, chooserTitle)
    if (context !is Activity) {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(chooser)
    } catch (t: Throwable) {
        withContext(Dispatchers.IO) { runCatching { file.delete() } }
        throw t
    }
}
