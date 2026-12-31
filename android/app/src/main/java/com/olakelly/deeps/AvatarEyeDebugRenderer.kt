package com.olakelly.deeps

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.max

object AvatarEyeDebugRenderer {

    fun render(
        bitmap: Bitmap,
        landmarks: AvatarEyeLandmarks
    ): Bitmap {

        val output = bitmap.copy(
            Bitmap.Config.ARGB_8888,
            true
        )

        val canvas = Canvas(output)

        val radius = max(3f, bitmap.width / 180f)
        val stroke = max(2f, bitmap.width / 300f)

        val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.CYAN
            style = Paint.Style.FILL
        }

        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.MAGENTA
            style = Paint.Style.FILL
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }

        val boundsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.YELLOW
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }

        canvas.drawRect(
            landmarks.faceBounds,
            boundsPaint
        )

        fun drawEye(
            points: List<android.graphics.PointF>,
            paint: Paint,
            lineColor: Int
        ) {
            if (points.isEmpty()) return

            linePaint.color = lineColor

            val path = Path()
            path.moveTo(points.first().x, points.first().y)

            for (i in 1 until points.size) {
                path.lineTo(points[i].x, points[i].y)
            }

            path.close()
            canvas.drawPath(path, linePaint)

            for (point in points) {
                canvas.drawCircle(
                    point.x,
                    point.y,
                    radius,
                    paint
                )
            }
        }

        drawEye(
            landmarks.leftEye,
            leftPaint,
            Color.CYAN
        )

        drawEye(
            landmarks.rightEye,
            rightPaint,
            Color.MAGENTA
        )

        return output
    }
}
