package com.theworld.transition.service

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.View
import android.view.animation.LinearInterpolator
import com.theworld.transition.data.TransitionSettings
import com.theworld.transition.effect.TimeStopRenderer

/**
 * Non-touchable transparent full-screen overlay played directly over the real Home Screen
 * right when the user unlocks the phone.
 */
@SuppressLint("ViewConstructor")
class TimeStopOverlayView(
    context: Context,
    private val renderer: TimeStopRenderer,
    private val settings: TransitionSettings,
    private val onFinished: () -> Unit
) : View(context) {

    private var progress: Float = 0.06f
    private var animator: ValueAnimator? = null

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun startAnimation() {
        animator?.cancel()
        val duration = settings.durationMs.coerceIn(450, 2000).toLong()
        animator = ValueAnimator.ofFloat(0.06f, 1f).apply {
            this.duration = duration
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                progress = anim.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onFinished()
                }

                override fun onAnimationCancel(animation: Animator) {
                    onFinished()
                }
            })
            start()
        }
    }

    fun cancelAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.drawOverlayTransition(
            canvas = canvas,
            width = width.toFloat(),
            height = height.toFloat(),
            progress = progress,
            settings = settings
        )
    }
}
