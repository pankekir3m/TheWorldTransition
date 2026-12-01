package com.theworld.transition.effect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import kotlin.math.cos
import kotlin.math.sin

/**
 * Loads user-selected wallpaper or synthesizes a high-contrast Time-Stop clock backdrop
 * for the interactive simulator and optional swipe lock screen mode.
 */
object DefaultArtwork {

    fun loadOrGenerateBackdrop(context: Context, customUri: String?, width: Int, height: Int): Bitmap {
        val targetW = width.coerceIn(360, 1440)
        val targetH = height.coerceIn(640, 2960)
        if (!customUri.isNullOrBlank()) {
            val loaded = loadScaledBitmap(context, Uri.parse(customUri), targetW, targetH)
            if (loaded != null) return loaded
        }
        return generateDefaultBackdrop(targetW, targetH)
    }

    private fun loadScaledBitmap(context: Context, uri: Uri, targetW: Int, targetH: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / sample > targetW * 2 || bounds.outHeight / sample > targetH * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val scale = maxOf(targetW.toFloat() / raw.width, targetH.toFloat() / raw.height)
            val scaledW = (raw.width * scale).toInt().coerceAtLeast(1)
            val scaledH = (raw.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
            if (scaled !== raw) raw.recycle()
            val x = ((scaledW - targetW) / 2).coerceAtLeast(0)
            val y = ((scaledH - targetH) / 2).coerceAtLeast(0)
            val cropped = Bitmap.createBitmap(
                scaled,
                x,
                y,
                targetW.coerceAtMost(scaledW - x),
                targetH.coerceAtMost(scaledH - y)
            )
            if (cropped !== scaled) scaled.recycle()
            cropped
        }.getOrNull()
    }

    fun generateDefaultBackdrop(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w * 0.5f
        val cy = h * 0.48f

        // Deep cosmic indigo-obsidian backdrop
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(0xFF070514.toInt(), 0xFF150D33.toInt(), 0xFF09061A.toInt()),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Central mystic aura glow
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, w * 0.72f,
                intArrayOf(0xAA7E22CE.toInt(), 0x552563EB.toInt(), 0x00000000),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, w * 0.72f, auraPaint)

        // Arcane clock outer/inner rings
        val ringRadius = w * 0.37f
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = w * 0.012f
            color = 0xCC9333EA.toInt()
        }
        canvas.drawCircle(cx, cy, ringRadius, ringPaint)

        ringPaint.strokeWidth = w * 0.005f
        ringPaint.color = 0xAA38BDF8.toInt()
        canvas.drawCircle(cx, cy, ringRadius * 0.82f, ringPaint)
        canvas.drawCircle(cx, cy, ringRadius * 1.14f, ringPaint)

        // Roman numeral tick bars around dial
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE879F9.toInt()
            strokeWidth = w * 0.008f
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val rIn = ringRadius * 0.85f
            val rOut = ringRadius * 0.97f
            canvas.drawLine(
                cx + (cos(angle) * rIn).toFloat(),
                cy + (sin(angle) * rIn).toFloat(),
                cx + (cos(angle) * rOut).toFloat(),
                cy + (sin(angle) * rOut).toFloat(),
                tickPaint
            )
        }

        // Subtle speed rays radiating from center
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 192, 132, 252)
            strokeWidth = w * 0.003f
        }
        for (i in 0 until 24) {
            val angle = Math.toRadians((i * 15).toDouble())
            val r1 = ringRadius * 0.35f
            val r2 = w * 0.85f
            canvas.drawLine(
                cx + (cos(angle) * r1).toFloat(),
                cy + (sin(angle) * r1).toFloat(),
                cx + (cos(angle) * r2).toFloat(),
                cy + (sin(angle) * r2).toFloat(),
                rayPaint
            )
        }

        // Stylized silhouette emblem at center-lower fist position
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, h * 0.56f, w * 0.24f,
                intArrayOf(0xFFE0F2FE.toInt(), 0xFFA855F7.toInt(), 0x00000000),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, h * 0.56f, w * 0.24f, corePaint)

        return bmp
    }
}
