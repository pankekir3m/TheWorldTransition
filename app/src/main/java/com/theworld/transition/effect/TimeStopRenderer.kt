package com.theworld.transition.effect

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import com.theworld.transition.data.PaletteStyle
import com.theworld.transition.data.TransitionSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared Time-Stop shockwave, negative inversion, clock dial, and bubble-cluster renderer.
 * Supports GPU AGSL RuntimeShader on Android 13+ with a Canvas/ColorMatrix fallback on Android 8-12.
 */
class TimeStopRenderer {

    private data class BubbleSpec(
        val dxFactor: Float,
        val dyFactor: Float,
        val radiusFactor: Float,
        val phaseOffset: Float
    )

    // Matches the clustered spherical refraction bubbles over the fist/center in the reference video
    private val bubbleCluster = listOf(
        BubbleSpec(0.00f, 0.00f, 0.062f, 0.00f),
        BubbleSpec(-0.072f, -0.025f, 0.052f, 0.06f),
        BubbleSpec(0.075f, -0.020f, 0.050f, 0.08f),
        BubbleSpec(-0.038f, 0.065f, 0.048f, 0.10f),
        BubbleSpec(0.042f, 0.068f, 0.046f, 0.12f),
        BubbleSpec(-0.110f, 0.035f, 0.038f, 0.14f),
        BubbleSpec(0.115f, 0.040f, 0.036f, 0.16f),
        BubbleSpec(0.00f, 0.120f, 0.042f, 0.18f),
        BubbleSpec(-0.055f, -0.085f, 0.035f, 0.20f),
        BubbleSpec(0.058f, -0.082f, 0.034f, 0.22f)
    )

    private val romanNumerals = arrayOf(
        "XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"
    )

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val invertPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val clipPath = Path()
    private val shaderMatrix = Matrix()
    private val dstRect = RectF()

    private var cachedBackdropId: Int = 0
    private var cachedBitmapShader: BitmapShader? = null

    private val agslHolder: AgslShaderHolder? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) AgslShaderHolder() else null

    /**
     * Renders the backdrop with real pixel-level negative inversion, radial shockwave refraction,
     * horizontal time-shear glitch strip, clock ring, and fist bubble cluster.
     *
     * @param progress 0f..1f animation progress (can also be driven interactively by swipe drag)
     */
    fun drawBackdropTransition(
        canvas: Canvas,
        width: Float,
        height: Float,
        backdrop: Bitmap,
        progress: Float,
        settings: TransitionSettings
    ) {
        if (width <= 0f || height <= 0f) return
        val p = progress.coerceIn(0f, 1f)
        val intensity = settings.intensity.coerceIn(0.2f, 1f)
        val cx = width * 0.5f
        val cy = height * 0.56f
        val maxRadius = sqrt(cx * cx + cy * cy) * 1.15f

        val waveCurve = computeWaveEnvelope(p)
        val invertAmount = computeInvertEnvelope(p) * intensity
        val shockRadius = computeShockRadius(p, maxRadius)

        val usedAgsl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && agslHolder != null && p > 0.005f) {
            agslHolder.drawWithShader(
                canvas = canvas,
                width = width,
                height = height,
                bitmapShader = obtainBitmapShader(backdrop, width, height),
                cx = cx,
                cy = cy,
                shockRadius = shockRadius,
                invertAmount = invertAmount,
                waveStrength = waveCurve * intensity,
                progress = p,
                paletteStyle = settings.paletteStyle
            )
        } else {
            false
        }

        if (!usedAgsl) {
            drawBackdropFallback(
                canvas = canvas,
                width = width,
                height = height,
                backdrop = backdrop,
                cx = cx,
                cy = cy,
                shockRadius = shockRadius,
                invertAmount = invertAmount,
                waveCurve = waveCurve * intensity,
                paletteStyle = settings.paletteStyle
            )
        }

        drawSharedEffects(
            canvas = canvas,
            width = width,
            height = height,
            cx = cx,
            cy = cy,
            shockRadius = shockRadius,
            progress = p,
            waveCurve = waveCurve * intensity,
            invertAmount = invertAmount,
            settings = settings,
            backdropShader = if (settings.showBubbleCluster) obtainBitmapShader(backdrop, width, height) else null
        )
    }

    /**
     * Renders the transparent WindowManager overlay over the live system Home Screen after unlock.
     */
    fun drawOverlayTransition(
        canvas: Canvas,
        width: Float,
        height: Float,
        progress: Float,
        settings: TransitionSettings
    ) {
        if (width <= 0f || height <= 0f) return
        val p = progress.coerceIn(0f, 1f)
        val intensity = settings.intensity.coerceIn(0.2f, 1f)
        val cx = width * 0.5f
        val cy = height * 0.56f
        val maxRadius = sqrt(cx * cx + cy * cy) * 1.15f

        val waveCurve = computeWaveEnvelope(p)
        val invertAmount = computeInvertEnvelope(p) * intensity
        val shockRadius = computeShockRadius(p, maxRadius)

        // Luminous inverted-tint flash dome expanding from center
        if (invertAmount > 0.01f) {
            val accent = settings.paletteStyle.accentHex.toInt()
            val secondary = settings.paletteStyle.secondaryHex.toInt()
            val flashAlpha = (invertAmount * 145f).toInt().coerceIn(0, 200)
            val coreColor = blendColor(Color.WHITE, secondary, 0.35f, flashAlpha)
            val midColor = blendColor(accent, Color.WHITE, 0.25f, (flashAlpha * 0.78f).toInt())
            val edgeColor = Color.argb(0, Color.red(accent), Color.green(accent), Color.blue(accent))

            fillPaint.shader = RadialGradient(
                cx, cy, max(shockRadius, 8f),
                intArrayOf(coreColor, midColor, edgeColor),
                floatArrayOf(0f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, shockRadius, fillPaint)
            fillPaint.shader = null
        }

        drawSharedEffects(
            canvas = canvas,
            width = width,
            height = height,
            cx = cx,
            cy = cy,
            shockRadius = shockRadius,
            progress = p,
            waveCurve = waveCurve * intensity,
            invertAmount = invertAmount,
            settings = settings,
            backdropShader = null
        )
    }

    private fun drawBackdropFallback(
        canvas: Canvas,
        width: Float,
        height: Float,
        backdrop: Bitmap,
        cx: Float,
        cy: Float,
        shockRadius: Float,
        invertAmount: Float,
        waveCurve: Float,
        paletteStyle: PaletteStyle
    ) {
        dstRect.set(0f, 0f, width, height)
        val zoom = 1f + waveCurve * 0.045f
        canvas.save()
        canvas.scale(zoom, zoom, cx, cy)
        basePaint.colorFilter = null
        canvas.drawBitmap(backdrop, null, dstRect, basePaint)
        canvas.restore()

        if (invertAmount > 0.01f && shockRadius > 4f) {
            invertPaint.colorFilter = buildNegativeColorFilter(invertAmount, paletteStyle)
            canvas.save()
            clipPath.reset()
            clipPath.addCircle(cx, cy, shockRadius, Path.Direction.CW)
            canvas.clipPath(clipPath)
            val innerScale = 1f + waveCurve * 0.08f
            canvas.scale(innerScale, innerScale, cx, cy)
            canvas.drawBitmap(backdrop, null, dstRect, invertPaint)
            canvas.restore()
        }
    }

    private fun drawSharedEffects(
        canvas: Canvas,
        width: Float,
        height: Float,
        cx: Float,
        cy: Float,
        shockRadius: Float,
        progress: Float,
        waveCurve: Float,
        invertAmount: Float,
        settings: TransitionSettings,
        backdropShader: BitmapShader?
    ) {
        val accent = settings.paletteStyle.accentHex.toInt()
        val secondary = settings.paletteStyle.secondaryHex.toInt()

        // 1. Horizontal mid-screen time-shear glitch band (visible in 00:00 - 00:01 of video)
        if (waveCurve > 0.12f) {
            val bandAlpha = ((waveCurve - 0.12f) * 195f).toInt().coerceIn(0, 170)
            val bandY = height * 0.46f
            val bandH = height * (0.012f + 0.018f * waveCurve)
            fillPaint.shader = null
            fillPaint.color = Color.argb(bandAlpha, 240, 248, 255)
            canvas.drawRect(0f, bandY - bandH * 0.5f, width, bandY + bandH * 0.5f, fillPaint)

            fillPaint.color = withAlpha(accent, (bandAlpha * 0.7f).toInt())
            canvas.drawRect(0f, bandY + bandH * 0.5f, width, bandY + bandH * 0.85f, fillPaint)
        }

        // 2. Expanding shockwave ring + secondary chromatic ring
        if (shockRadius > 4f && waveCurve > 0.01f) {
            val ringAlpha = (waveCurve * 240f).toInt().coerceIn(0, 255)
            strokePaint.strokeWidth = width * (0.014f + 0.024f * waveCurve)
            strokePaint.color = Color.argb(ringAlpha, 255, 255, 255)
            canvas.drawCircle(cx, cy, shockRadius, strokePaint)

            strokePaint.strokeWidth = width * 0.010f
            strokePaint.color = withAlpha(secondary, (ringAlpha * 0.88f).toInt())
            canvas.drawCircle(cx, cy, (shockRadius * 0.94f).coerceAtLeast(1f), strokePaint)

            strokePaint.strokeWidth = width * 0.008f
            strokePaint.color = withAlpha(accent, (ringAlpha * 0.75f).toInt())
            canvas.drawCircle(cx, cy, shockRadius * 1.04f, strokePaint)
        }

        // 3. Rotating arcane Roman numeral clock ring
        if (settings.showClockRing && waveCurve > 0.02f) {
            drawClockRing(canvas, width, cx, height * 0.44f, progress, waveCurve, accent, secondary)
        }

        // 4. Clustered Star-Platinum fist lens refraction bubbles
        if (settings.showBubbleCluster && progress > 0.04f && progress < 0.96f) {
            drawBubbleCluster(
                canvas = canvas,
                width = width,
                cx = cx,
                cy = cy,
                progress = progress,
                invertAmount = invertAmount,
                accent = accent,
                secondary = secondary,
                backdropShader = backdropShader,
                paletteStyle = settings.paletteStyle
            )
        }
    }

    private fun drawClockRing(
        canvas: Canvas,
        width: Float,
        cx: Float,
        cy: Float,
        progress: Float,
        waveCurve: Float,
        accent: Int,
        secondary: Int
    ) {
        val radius = width * (0.31f + 0.14f * sin(progress * PI).toFloat())
        val alpha = (waveCurve * 225f).toInt().coerceIn(0, 230)
        val rotationDeg = progress * 48f

        canvas.save()
        canvas.rotate(rotationDeg, cx, cy)

        strokePaint.strokeWidth = width * 0.007f
        strokePaint.color = withAlpha(accent, alpha)
        canvas.drawCircle(cx, cy, radius, strokePaint)

        strokePaint.strokeWidth = width * 0.0035f
        strokePaint.color = withAlpha(secondary, (alpha * 0.85f).toInt())
        canvas.drawCircle(cx, cy, radius * 0.78f, strokePaint)

        textPaint.textSize = width * 0.036f
        textPaint.color = Color.argb(alpha, 248, 250, 252)

        for (i in romanNumerals.indices) {
            val angleRad = Math.toRadians((i * 30 - 90).toDouble())
            val tx = cx + (cos(angleRad) * radius * 0.89f).toFloat()
            val ty = cy + (sin(angleRad) * radius * 0.89f).toFloat() + textPaint.textSize * 0.35f
            canvas.drawText(romanNumerals[i], tx, ty, textPaint)
        }

        // Sweeping clock hands snapping at time-stop
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = width * 0.009f
        strokePaint.color = Color.argb(alpha, 255, 255, 255)
        val hourAngle = Math.toRadians((-45.0 - progress * 90.0))
        val minAngle = Math.toRadians((-165.0 + progress * 240.0))
        canvas.drawLine(
            cx, cy,
            cx + (cos(hourAngle) * radius * 0.45f).toFloat(),
            cy + (sin(hourAngle) * radius * 0.45f).toFloat(),
            strokePaint
        )
        strokePaint.strokeWidth = width * 0.006f
        strokePaint.color = withAlpha(secondary, alpha)
        canvas.drawLine(
            cx, cy,
            cx + (cos(minAngle) * radius * 0.68f).toFloat(),
            cy + (sin(minAngle) * radius * 0.68f).toFloat(),
            strokePaint
        )
        canvas.restore()
    }

    private fun drawBubbleCluster(
        canvas: Canvas,
        width: Float,
        cx: Float,
        cy: Float,
        progress: Float,
        invertAmount: Float,
        accent: Int,
        secondary: Int,
        backdropShader: BitmapShader?,
        paletteStyle: PaletteStyle
    ) {
        val clusterEnvelope = sin(min(1f, progress / 0.92f) * PI).toFloat().pow(0.75f)
        if (clusterEnvelope <= 0.02f) return

        val spread = 0.65f + 0.55f * sin(min(1f, progress * 1.15f) * PI * 0.5f).toFloat()
        val alpha = (clusterEnvelope * 235f).toInt().coerceIn(0, 240)

        for (spec in bubbleCluster) {
            val localPulse = sin(
                ((progress - spec.phaseOffset * 0.45f).coerceIn(0f, 1f)) * PI
            ).toFloat()
            if (localPulse <= 0.02f) continue

            val bx = cx + spec.dxFactor * width * spread
            val by = cy + spec.dyFactor * width * spread
            val br = spec.radiusFactor * width * (0.45f + 0.65f * localPulse)

            if (backdropShader != null) {
                fillPaint.shader = backdropShader
                fillPaint.colorFilter = buildNegativeColorFilter(
                    max(0.55f, invertAmount),
                    paletteStyle
                )
                canvas.drawCircle(bx, by, br, fillPaint)
                fillPaint.colorFilter = null
                fillPaint.shader = null
            }

            // Glassy dark-center + luminous highlight ring (matching the fist bubbles in the video)
            fillPaint.shader = RadialGradient(
                bx, by, br,
                intArrayOf(
                    Color.argb((alpha * 0.58f).toInt(), 12, 10, 24),
                    withAlpha(accent, (alpha * 0.35f).toInt()),
                    Color.argb((alpha * 0.85f).toInt(), 240, 249, 255)
                ),
                floatArrayOf(0f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(bx, by, br, fillPaint)
            fillPaint.shader = null

            strokePaint.strokeWidth = width * 0.0045f
            strokePaint.color = withAlpha(secondary, (alpha * 0.9f).toInt())
            canvas.drawCircle(bx, by, br, strokePaint)
        }
    }

    private fun obtainBitmapShader(backdrop: Bitmap, width: Float, height: Float): BitmapShader {
        val id = System.identityHashCode(backdrop)
        val existing = cachedBitmapShader
        val shader = if (existing != null && cachedBackdropId == id) {
            existing
        } else {
            BitmapShader(backdrop, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                cachedBitmapShader = it
                cachedBackdropId = id
            }
        }
        shaderMatrix.reset()
        shaderMatrix.setScale(width / backdrop.width.toFloat(), height / backdrop.height.toFloat())
        shader.setLocalMatrix(shaderMatrix)
        return shader
    }

    private fun computeWaveEnvelope(p: Float): Float {
        if (p <= 0.002f) return 0f
        return when {
            p < 0.08f -> 0.45f + 0.55f * (p / 0.08f).pow(0.5f)
            p < 0.48f -> 1f
            else -> (1f - ((p - 0.48f) / 0.52f)).coerceIn(0f, 1f).pow(1.35f)
        }
    }

    private fun computeInvertEnvelope(p: Float): Float {
        if (p <= 0.002f) return 0f
        // Instant snap into negative burst, holds briefly, then snaps back
        return when {
            p < 0.06f -> 0.55f + 0.45f * (p / 0.06f)
            p < 0.42f -> 1f
            else -> (1f - ((p - 0.42f) / 0.58f)).coerceIn(0f, 1f).pow(1.45f)
        }
    }

    private fun computeShockRadius(p: Float, maxRadius: Float): Float {
        if (p <= 0.002f) return 0f
        // Explosive initial shockwave radius that expands fast
        val expand = if (p <= 0.45f) {
            val t = (p / 0.45f).coerceIn(0f, 1f)
            0.22f + 0.78f * (1f - (1f - t).pow(3.2f))
        } else {
            val t = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
            1f + 0.14f * t
        }
        return maxRadius * expand
    }

    private fun buildNegativeColorFilter(amount: Float, style: PaletteStyle): ColorMatrixColorFilter {
        val a = amount.coerceIn(0f, 1f)
        val scale = 1f - 2f * a
        val offset = 255f * a
        val rTint = if (style == PaletteStyle.STAR_PLATINUM_VIOLET) 1.06f else 1.0f
        val gTint = if (style == PaletteStyle.THE_WORLD_NEGATIVE) 0.94f else 1.0f
        val bTint = if (style == PaletteStyle.CLASSIC_INVERT) 1.0f else 1.10f

        val matrix = ColorMatrix(
            floatArrayOf(
                scale * rTint, 0f, 0f, 0f, offset,
                0f, scale * gTint, 0f, 0f, offset,
                0f, 0f, scale * bTint, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        return ColorMatrixColorFilter(matrix)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun blendColor(c1: Int, c2: Int, ratio: Float, alpha: Int): Int {
        val r = (Color.red(c1) * (1f - ratio) + Color.red(c2) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * (1f - ratio) + Color.green(c2) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * (1f - ratio) + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        return Color.argb(alpha.coerceIn(0, 255), r, g, b)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private class AgslShaderHolder {
        private val shaderCode = """
            uniform shader image;
            uniform float2 resolution;
            uniform float2 center;
            uniform float shockRadius;
            uniform float invertAmount;
            uniform float waveStrength;
            uniform float progress;
            uniform float3 tintColor;

            half4 main(float2 fragCoord) {
                float2 delta = fragCoord - center;
                float dist = length(delta);
                float2 dir = dist > 0.001 ? delta / dist : float2(0.0, 0.0);

                // Radial shockwave displacement ring
                float ringWidth = resolution.x * 0.22;
                float ringDist = abs(dist - shockRadius);
                float ringFactor = max(0.0, 1.0 - ringDist / ringWidth);
                float warp = sin(ringFactor * 3.14159) * waveStrength * resolution.x * 0.048;

                // Horizontal mid-screen time-shear band
                float shearBand = smoothstep(0.025, 0.0, abs(fragCoord.y / resolution.y - 0.46));
                float2 shearOffset = float2(shearBand * waveStrength * resolution.x * 0.045 * sin(progress * 24.0), 0.0);

                float2 uv = fragCoord - dir * warp + shearOffset;
                float chroma = (ringFactor * 0.018 + 0.006 * waveStrength) * resolution.x;

                half r = image.eval(uv + dir * chroma).r;
                half g = image.eval(uv).g;
                half b = image.eval(uv - dir * chroma).b;
                half3 col = half3(r, g, b);

                // Negative inversion inside the expanding shockwave dome
                float inside = 1.0 - smoothstep(shockRadius - resolution.x * 0.08, shockRadius + 4.0, dist);
                half3 inverted = half3(1.0) - col;
                inverted *= half3(tintColor);
                col = mix(col, inverted, half(invertAmount * inside));

                // Luminous rim flash right on the shockwave ring
                col += half3(ringFactor * waveStrength * 0.45);
                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """.trimIndent()

        private val runtimeShader = RuntimeShader(shaderCode)
        private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun drawWithShader(
            canvas: Canvas,
            width: Float,
            height: Float,
            bitmapShader: BitmapShader,
            cx: Float,
            cy: Float,
            shockRadius: Float,
            invertAmount: Float,
            waveStrength: Float,
            progress: Float,
            paletteStyle: PaletteStyle
        ): Boolean {
            return runCatching {
                runtimeShader.setInputShader("image", bitmapShader)
                runtimeShader.setFloatUniform("resolution", width, height)
                runtimeShader.setFloatUniform("center", cx, cy)
                runtimeShader.setFloatUniform("shockRadius", shockRadius)
                runtimeShader.setFloatUniform("invertAmount", invertAmount)
                runtimeShader.setFloatUniform("waveStrength", waveStrength)
                runtimeShader.setFloatUniform("progress", progress)

                val tint = when (paletteStyle) {
                    PaletteStyle.THE_WORLD_NEGATIVE -> floatArrayOf(1.04f, 0.92f, 1.12f)
                    PaletteStyle.STAR_PLATINUM_VIOLET -> floatArrayOf(1.08f, 0.96f, 1.10f)
                    PaletteStyle.CLASSIC_INVERT -> floatArrayOf(1.0f, 1.0f, 1.0f)
                }
                runtimeShader.setFloatUniform("tintColor", tint[0], tint[1], tint[2])
                shaderPaint.shader = runtimeShader
                canvas.drawRect(0f, 0f, width, height, shaderPaint)
                true
            }.getOrDefault(false)
        }
    }
}
