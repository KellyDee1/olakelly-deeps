package com.olakelly.deeps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import kotlin.math.max
import kotlin.math.min

class AvatarBlinkAnimator(
    private val onFrame: (Bitmap) -> Unit
) {

    private val handler = Handler(Looper.getMainLooper())

    private var originalBitmap: Bitmap? = null
    private var landmarks: AvatarEyeLandmarks? = null
    private var animationRunning = false
    private var blinkProgress = 0f

    private val paint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
    )

    fun setAvatar(
        bitmap: Bitmap,
        eyeLandmarks: AvatarEyeLandmarks
    ) {
        stop()

        originalBitmap = bitmap.copy(
            Bitmap.Config.ARGB_8888,
            false
        )

        landmarks = eyeLandmarks
        blinkProgress = 0f

        renderFrame()
    }

    fun startBlink() {
        if (animationRunning) return
        if (originalBitmap == null || landmarks == null) return

        animationRunning = true
        blinkProgress = 0f

        animateClosing()
    }

    private fun animateClosing() {
        if (!animationRunning) return

        blinkProgress = min(1f, blinkProgress + 0.2f)
        renderFrame()

        if (blinkProgress < 1f) {
            handler.postDelayed(
                { animateClosing() },
                25L
            )
        } else {
            handler.postDelayed(
                { animateOpening() },
                70L
            )
        }
    }

    private fun animateOpening() {
        if (!animationRunning) return

        blinkProgress = max(0f, blinkProgress - 0.2f)
        renderFrame()

        if (blinkProgress > 0f) {
            handler.postDelayed(
                { animateOpening() },
                25L
            )
        } else {
            animationRunning = false
        }
    }

    private fun renderFrame() {
        val source = originalBitmap ?: return
        val eyeData = landmarks ?: return

        val output = source.copy(
            Bitmap.Config.ARGB_8888,
            true
        )

        val canvas = Canvas(output)

        drawEyeClosure(
            canvas,
            eyeData.leftEye,
            source.width,
            source.height
        )

        drawEyeClosure(
            canvas,
            eyeData.rightEye,
            source.width,
            source.height
        )

        onFrame(output)
    }

    private fun drawEyeClosure(
        canvas: Canvas,
        points: List<PointF>,
        width: Int,
        height: Int
    ) {
        if (points.size < 4 || blinkProgress <= 0f) return

        val minX = points.minOf { it.x }
        val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }
        val maxY = points.maxOf { it.y }

        val centerY = (minY + maxY) / 2f

        val closureHeight =
            (maxY - minY) * blinkProgress

        val eyeRect = RectF(
            minX,
            centerY - closureHeight / 2f,
            maxX,
            centerY + closureHeight / 2f
        )

        paint.style = Paint.Style.FILL
        paint.color = 0xFF6B493A.toInt()

        canvas.drawOval(
            eyeRect,
            paint
        )
    }

    fun stop() {
        animationRunning = false
        handler.removeCallbacksAndMessages(null)
        blinkProgress = 0f
    }

    fun release() {
        stop()
        originalBitmap?.recycle()
        originalBitmap = null
        landmarks = null
    }
}
