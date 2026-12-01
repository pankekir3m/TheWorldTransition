package com.theworld.transition.service

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.theworld.transition.data.TransitionSettings
import com.theworld.transition.effect.DefaultArtwork
import com.theworld.transition.effect.TimeStopRenderer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Interactive custom Swipe Lock Screen overlay.
 * Tracks the user's upward finger swipe in real time to drive negative inversion and shockwave,
 * then bursts into the Home Screen with the Time-Stop sound effect.
 */
@SuppressLint("ViewConstructor")
class SwipeLockOverlayView(
    context: Context,
    private val renderer: TimeStopRenderer,
    private val preloadedBackdrop: Bitmap?,
    private val settings: TransitionSettings,
    private val onUnlockBurst: () -> Unit,
    private val onFinished: () -> Unit
) : View(context) {

    private var ownBackdrop: Bitmap? = null
    private val activeBackdrop: Bitmap?
        get() = preloadedBackdrop ?: ownBackdrop

    private var dragStartY = 0f
    private var dragProgress = 0f // 0..1 while swiping
    private var animProgress = 0f // 0..1 full transition
    private var isUnlocking = false
    private var velocityTracker: VelocityTracker? = null
    private var activeAnimator: ValueAnimator? = null

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE, d MMM", Locale("tr", "TR"))

    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(242, 248, 250, 252)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-light", Typeface.BOLD)
        setShadowLayer(18f, 0f, 4f, Color.argb(140, 15, 10, 35))
    }

    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 226, 232, 240)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(10f, 0f, 2f, Color.argb(140, 15, 10, 35))
    }

    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 248, 250, 252)
        textAlign = Paint.Align.CENTER
    }

    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 255, 255, 255)
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (preloadedBackdrop == null && w > 0 && h > 0) {
            ownBackdrop?.recycle()
            ownBackdrop = DefaultArtwork.loadOrGenerateBackdrop(
                context = context,
                customUri = settings.customWallpaperUri,
                width = w.coerceAtMost(720),
                height = h.coerceAtMost(1600)
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isUnlocking) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activeAnimator?.cancel()
                dragStartY = event.y
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()?.apply { addMovement(event) }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val deltaUp = (dragStartY - event.y).coerceAtLeast(0f)
                val maxDrag = (height * 0.42f).coerceAtLeast(180f)
                dragProgress = (deltaUp / maxDrag).coerceIn(0f, 1f)
                animProgress = dragProgress * 0.34f
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null

                if (dragProgress >= 0.30f || vy < -1300f) {
                    triggerUnlockTransition()
                } else {
                    snapBackToLock()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun snapBackToLock() {
        activeAnimator?.cancel()
        activeAnimator = ValueAnimator.ofFloat(dragProgress, 0f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                dragProgress = it.animatedValue as Float
                animProgress = dragProgress * 0.34f
                invalidate()
            }
            start()
        }
    }

    private fun triggerUnlockTransition() {
        if (isUnlocking) return
        isUnlocking = true
        onUnlockBurst()

        activeAnimator?.cancel()
        val startP = animProgress.coerceAtLeast(0.14f)
        val remainingDuration = (settings.durationMs * (1f - startP * 0.55f))
            .toLong()
            .coerceIn(500L, 2200L)

        activeAnimator = ValueAnimator.ofFloat(startP, 1f).apply {
            duration = remainingDuration
            interpolator = LinearInterpolator()
            addUpdateListener {
                animProgress = it.animatedValue as Float
                // Fade out the entire lock screen during the final 35% to reveal the real home screen
                alpha = if (animProgress > 0.65f) {
                    (1f - (animProgress - 0.65f) / 0.35f).coerceIn(0f, 1f)
                } else {
                    1f
                }
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    cleanup()
                    onFinished()
                }

                override fun onAnimationCancel(animation: Animator) {
                    cleanup()
                    onFinished()
                }
            })
            start()
        }
    }

    fun cleanup() {
        activeAnimator?.cancel()
        activeAnimator = null
        velocityTracker?.recycle()
        velocityTracker = null
        ownBackdrop?.recycle()
        ownBackdrop = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val bmp = activeBackdrop ?: return
        renderer.drawBackdropTransition(
            canvas = canvas,
            width = w,
            height = h,
            backdrop = bmp,
            progress = animProgress,
            settings = settings
        )

        // Lock screen clock & date fade up while swiping
        val uiFade = (1f - (if (isUnlocking) animProgress * 3.2f else dragProgress * 1.4f)).coerceIn(0f, 1f)
        if (uiFade > 0.01f) {
            val now = Date()
            val shiftY = -h * 0.08f * (if (isUnlocking) animProgress else dragProgress)

            datePaint.textSize = w * 0.044f
            datePaint.alpha = (uiFade * 220).toInt()
            canvas.drawText(dateFormat.format(now), w * 0.5f, h * 0.165f + shiftY, datePaint)

            clockPaint.textSize = w * 0.215f
            clockPaint.alpha = (uiFade * 242).toInt()
            canvas.drawText(timeFormat.format(now), w * 0.5f, h * 0.275f + shiftY, clockPaint)

            hintPaint.textSize = w * 0.036f
            hintPaint.alpha = (uiFade * 190).toInt()
            canvas.drawText("Ana ekrana geçmek için yukarı kaydır", w * 0.5f, h * 0.89f, hintPaint)

            pillPaint.alpha = (uiFade * 210).toInt()
            val pillW = w * 0.34f
            val pillH = h * 0.006f
            canvas.drawRoundRect(
                w * 0.5f - pillW * 0.5f,
                h * 0.945f,
                w * 0.5f + pillW * 0.5f,
                h * 0.945f + pillH,
                pillH,
                pillH,
                pillPaint
            )
        }
    }
}
