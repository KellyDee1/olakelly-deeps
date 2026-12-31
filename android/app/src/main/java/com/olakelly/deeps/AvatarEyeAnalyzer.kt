package com.olakelly.deeps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.Rect
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions

data class AvatarEyeLandmarks(
    val faceBounds: Rect,
    val leftEye: List<PointF>,
    val rightEye: List<PointF>,
    val headYaw: Float,
    val headPitch: Float,
    val headRoll: Float
) {
    val hasBothEyes: Boolean
        get() = leftEye.size >= 16 && rightEye.size >= 16
}

object AvatarEyeAnalyzer {

    fun analyze(
        context: Context,
        bitmap: Bitmap,
        onResult: (AvatarEyeLandmarks?, String?) -> Unit
    ) {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(
                FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE
            )
            .setContourMode(
                FaceDetectorOptions.CONTOUR_MODE_ALL
            )
            .build()

        val detector: FaceDetector =
            FaceDetection.getClient(options)

        val inputImage = InputImage.fromBitmap(bitmap, 0)

        detector.process(inputImage)
            .addOnSuccessListener(
                ContextCompat.getMainExecutor(context)
            ) { faces ->

                val face: Face? = faces.firstOrNull()

                if (face == null) {
                    onResult(
                        null,
                        "No face detected. Please use a clear, front-facing portrait."
                    )
                    return@addOnSuccessListener
                }

                val leftEye = face.getContour(
                    FaceContour.LEFT_EYE
                )?.points?.map {
                    PointF(it.x, it.y)
                } ?: emptyList()

                val rightEye = face.getContour(
                    FaceContour.RIGHT_EYE
                )?.points?.map {
                    PointF(it.x, it.y)
                } ?: emptyList()

                val result = AvatarEyeLandmarks(
                    faceBounds = Rect(face.boundingBox),
                    leftEye = leftEye,
                    rightEye = rightEye,
                    headYaw = face.headEulerAngleY,
                    headPitch = face.headEulerAngleX,
                    headRoll = face.headEulerAngleZ
                )

                if (!result.hasBothEyes) {
                    onResult(
                        result,
                        "Face detected, but both eye contours could not be identified clearly."
                    )
                } else {
                    onResult(result, null)
                }
            }
            .addOnFailureListener(
                ContextCompat.getMainExecutor(context)
            ) { error ->
                onResult(
                    null,
                    error.message ?: "Eye detection failed."
                )
            }
            .addOnCompleteListener {
                detector.close()
            }
    }
}
