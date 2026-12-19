/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.notification

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.android.settings.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Large circular button that morphs into a rotating scalloped Material 3 Expressive badge with
 * a pulsing halo while identifying a song.
 */
class ScallopedIdentifyButton
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val haloPath = Path()
    private val iconDrawable: Drawable? =
        ContextCompat.getDrawable(context, R.drawable.ic_now_playing_note)?.mutate()

    var showIcon = true
    private var identifying = false
    private var morphProgress = 0f
    private var rotationAngle = 0f
    private var pulsePhase = 0f

    private var accentColor = Color.parseColor("#6E7075")
    private var accentSecondaryColor = Color.parseColor("#8D9096")

    private var spinAnimator: ValueAnimator? = null
    private var morphAnimator: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
        iconDrawable?.setTint(Color.WHITE)
    }

    fun setColors(primary: Int, secondary: Int) {
        accentColor = primary
        accentSecondaryColor = secondary
        invalidate()
    }

    fun setIdentifying(active: Boolean) {
        if (identifying == active) return
        identifying = active

        morphAnimator?.cancel()
        morphAnimator =
            ValueAnimator.ofFloat(morphProgress, if (active) 1f else 0f).apply {
                duration = 320L
                addUpdateListener {
                    morphProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }

        if (active) {
            if (spinAnimator == null) {
                spinAnimator =
                    ValueAnimator.ofFloat(0f, 360f).apply {
                        duration = 7000L
                        repeatCount = ValueAnimator.INFINITE
                        interpolator = LinearInterpolator()
                        addUpdateListener {
                            rotationAngle = it.animatedValue as Float
                            pulsePhase = (rotationAngle / 360f) * (2f * PI.toFloat()) * 3f
                            invalidate()
                        }
                        start()
                    }
            }
        } else {
            spinAnimator?.cancel()
            spinAnimator = null
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        spinAnimator?.cancel()
        spinAnimator = null
        morphAnimator?.cancel()
        morphAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxRadius = min(width, height) / 2f
        val baseRadius = maxRadius * 0.72f

        if (morphProgress > 0.01f) {
            val pulseScale = 1f + 0.05f * sin(pulsePhase)
            val haloRadius = baseRadius * (1.16f + 0.06f * morphProgress) * pulseScale
            haloPaint.color =
                Color.argb(
                    (50 * morphProgress).toInt(),
                    Color.red(accentColor),
                    Color.green(accentColor),
                    Color.blue(accentColor),
                )
            buildScallopedPath(haloPath, cx, cy, haloRadius, 0.075f * morphProgress, -rotationAngle * 0.6f)
            canvas.drawPath(haloPath, haloPaint)
        }

        mainPaint.shader =
            LinearGradient(
                cx - baseRadius,
                cy - baseRadius,
                cx + baseRadius,
                cy + baseRadius,
                accentSecondaryColor,
                accentColor,
                Shader.TileMode.CLAMP,
            )

        if (morphProgress <= 0.01f) {
            canvas.drawCircle(cx, cy, baseRadius, mainPaint)
        } else {
            buildScallopedPath(path, cx, cy, baseRadius, 0.075f * morphProgress, rotationAngle)
            canvas.drawPath(path, mainPaint)
        }

        if (showIcon) {
            iconDrawable?.let { icon ->
                val iconSize = (baseRadius * 0.78f).toInt()
                val left = (cx - iconSize / 2f).toInt()
                val top = (cy - iconSize / 2f).toInt()
                icon.setBounds(left, top, left + iconSize, top + iconSize)
                icon.draw(canvas)
            }
        }
    }

    private fun buildScallopedPath(
        target: Path,
        cx: Float,
        cy: Float,
        radius: Float,
        amplitude: Float,
        angleDeg: Float,
    ) {
        target.reset()
        val lobes = 10
        val steps = 120
        val angleRad = Math.toRadians(angleDeg.toDouble())
        for (i in 0..steps) {
            val theta = (i.toDouble() / steps) * 2.0 * PI
            val r = radius * (1.0 + amplitude * sin(lobes * theta))
            val x = (cx + r * cos(theta + angleRad)).toFloat()
            val y = (cy + r * sin(theta + angleRad)).toFloat()
            if (i == 0) {
                target.moveTo(x, y)
            } else {
                target.lineTo(x, y)
            }
        }
        target.close()
    }
}

/** Decorative animated audio waveform bars shown beside the recognized song's album art. */
class AmbientWaveformView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val barPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(135, 255, 255, 255) }
    private val rect = RectF()
    private var phase = 0f
    private var animator: ValueAnimator? = null

    fun startAnimation() {
        if (animator != null) return
        animator =
            ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
                duration = 2200L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    phase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimation()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val count = 5
        val gap = width / (count * 2f)
        val barWidth = gap * 1.05f
        val maxHeight = height * 0.85f
        val centerY = height / 2f

        for (i in 0 until count) {
            val normalized = 0.35f + 0.65f * ((sin(phase + i * 0.9f) + 1f) / 2f)
            val barH = maxHeight * normalized
            val left = i * (barWidth + gap * 0.9f) + gap * 0.4f
            rect.set(left, centerY - barH / 2f, left + barWidth, centerY + barH / 2f)
            val r = barWidth / 2f
            canvas.drawRoundRect(rect, r, r, barPaint)
        }
    }
}
