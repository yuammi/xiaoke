package cn.wust.campus.notify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import cn.wust.campus.R
import cn.wust.campus.data.prefs.AppIconPreset
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.AppThemePalette
import cn.wust.campus.data.prefs.LiveIslandIcon
import cn.wust.campus.data.prefs.LiveIslandLargeIconMode
import cn.wust.campus.data.prefs.LiveIslandTrackerMode
import cn.wust.campus.data.prefs.LiveNotifyConfig
import cn.wust.campus.ui.theme.ThemeColorEngine
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * 实况通知/灵动岛图标与图片渲染工具：
 * - 负责将用户选择的胶囊图标、应用图标、配色徽章或本地相册图片缩放裁剪为轻量 IPC 安全尺寸（<= 256px）；
 * - 避免超大原图直接传入 Notification.setLargeIcon 触发 TransactionTooLargeException。
 */
object LiveIslandIconRenderer {
    private const val CUSTOM_IMAGE_FILE = "live_island_avatar.png"
    private const val LARGE_ICON_PX = 192
    private const val TRACKER_ICON_PX = 64

    @DrawableRes
    fun smallIconRes(icon: LiveIslandIcon): Int = when (icon) {
        LiveIslandIcon.CALENDAR -> R.drawable.ic_notification
        LiveIslandIcon.BOOK -> R.drawable.ic_live_book
        LiveIslandIcon.CAP -> R.drawable.ic_live_cap
        LiveIslandIcon.ALARM -> R.drawable.ic_live_alarm
        LiveIslandIcon.SPARK -> R.drawable.ic_live_spark
        LiveIslandIcon.MASCOT -> R.drawable.ic_live_bear
    }

    fun resolveThemePrimaryArgb(settings: AppSettings): Long {
        val seed = ThemeColorEngine.presetSeedArgb(settings.themePalette, settings.customThemeSeedHex)
        return ThemeColorEngine.buildPaletteFromSeed(
            seedArgb = seed,
            dark = false,
            chromaPercent = settings.themeChromaPercent,
            style = settings.themeStyle,
            contrast = settings.themeContrast
        ).primary
    }

    fun buildLargeIconBitmap(
        context: Context,
        config: LiveNotifyConfig,
        appIcon: AppIconPreset,
        accentArgb: Long
    ): Bitmap? {
        return when (config.largeIconMode) {
            LiveIslandLargeIconMode.NONE -> null
            LiveIslandLargeIconMode.TINTED_BADGE -> renderTintedBadgeBitmap(context, config.capsuleIcon, accentArgb, LARGE_ICON_PX)
            LiveIslandLargeIconMode.CUSTOM_IMAGE -> {
                loadCustomBitmap(config.customLargeIconPath, LARGE_ICON_PX)
                    ?: renderAppIconBitmap(context, appIcon, LARGE_ICON_PX)
            }
            LiveIslandLargeIconMode.APP_ICON -> renderAppIconBitmap(context, appIcon, LARGE_ICON_PX)
        }
    }

    fun buildTrackerIcon(
        context: Context,
        config: LiveNotifyConfig,
        accentArgb: Long
    ): Icon? {
        return when (config.trackerMode) {
            LiveIslandTrackerMode.NONE -> null
            LiveIslandTrackerMode.DOT -> Icon.createWithBitmap(renderTrackerDotBitmap(accentArgb, TRACKER_ICON_PX))
            LiveIslandTrackerMode.CAPSULE_ICON -> Icon.createWithBitmap(
                renderTintedBadgeBitmap(context, config.capsuleIcon, accentArgb, TRACKER_ICON_PX)
            )
        }
    }

    fun saveCustomIslandImage(context: Context, sourceUri: Uri): String? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sampleSize = 1
            val minDim = min(srcW, srcH)
            while (minDim / (sampleSize * 2) >= 256) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return null

            val cropped = centerCropSquare(decoded, 256)
            if (cropped !== decoded) decoded.recycle()

            val outFile = File(context.filesDir, CUSTOM_IMAGE_FILE)
            FileOutputStream(outFile).use { fos ->
                cropped.compress(Bitmap.CompressFormat.PNG, 92, fos)
            }
            cropped.recycle()
            outFile.absolutePath
        }.getOrNull()
    }

    fun clearCustomIslandImage(context: Context) {
        runCatching {
            val f = File(context.filesDir, CUSTOM_IMAGE_FILE)
            if (f.exists()) f.delete()
        }
    }

    private fun loadCustomBitmap(path: String?, sizePx: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val raw = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val sq = centerCropSquare(raw, sizePx)
            if (sq !== raw) raw.recycle()
            clipRoundedSquare(sq, sizePx * 0.24f).also { if (it !== sq) sq.recycle() }
        }.getOrNull()
    }

    private fun renderAppIconBitmap(context: Context, preset: AppIconPreset, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        val radius = sizePx * 0.24f
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                sizePx * 0.80f,
                sizePx * 0.18f,
                sizePx * 1.05f,
                intArrayOf(preset.lightHex.toInt(), preset.bgHex.toInt(), preset.darkHex.toInt()),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, bgPaint)

        val fg = BitmapFactory.decodeResource(context.resources, R.drawable.app_icon_preview_fg)
        if (fg != null) {
            canvas.drawBitmap(fg, null, Rect(0, 0, sizePx, sizePx), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            fg.recycle()
        }
        canvas.restore()
        return out
    }

    private fun renderTintedBadgeBitmap(
        context: Context,
        icon: LiveIslandIcon,
        accentArgb: Long,
        sizePx: Int
    ): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentArgb.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, sizePx * 0.48f, fillPaint)

        val drawable = ContextCompat.getDrawable(context, smallIconRes(icon))?.mutate()
        if (drawable != null) {
            DrawableCompat.setTint(drawable, Color.WHITE)
            val pad = (sizePx * 0.24f).toInt()
            drawable.setBounds(pad, pad, sizePx - pad, sizePx - pad)
            drawable.draw(canvas)
        }
        return out
    }

    private fun renderTrackerDotBitmap(accentArgb: Long, sizePx: Int): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentArgb.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, sizePx * 0.44f, ringPaint)
        canvas.drawCircle(cx, cy, sizePx * 0.32f, dotPaint)
        return out
    }

    private fun centerCropSquare(src: Bitmap, targetSize: Int): Bitmap {
        val minEdge = min(src.width, src.height)
        val left = (src.width - minEdge) / 2
        val top = (src.height - minEdge) / 2
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(
            src,
            Rect(left, top, left + minEdge, top + minEdge),
            Rect(0, 0, targetSize, targetSize),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        )
        return out
    }

    private fun clipRoundedSquare(src: Bitmap, radius: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val path = Path().apply {
            addRoundRect(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), radius, radius, Path.Direction.CW)
        }
        canvas.clipPath(path)
        canvas.drawBitmap(src, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
        return out
    }
}
