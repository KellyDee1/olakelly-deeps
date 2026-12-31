package com.olakelly.deeps

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class LiveAvatarActivity : FragmentActivity() {

    private val bg = Color.rgb(9, 12, 27)
    private val white = Color.WHITE
    private val muted = Color.rgb(164, 175, 198)
    private val accent = Color.rgb(139, 113, 255)

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var trackingText: TextView
    private lateinit var cameraButton: Button

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageAnalysis: ImageAnalysis? = null

    private lateinit var cameraExecutor: ExecutorService
    private lateinit var faceDetector: FaceDetector

    private val cameraPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                startCamera()
            } else {
                statusText.text = "Camera permission is required."
                cameraButton.text = "TRY AGAIN"
                cameraButton.isEnabled = true
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(
                FaceDetectorOptions.PERFORMANCE_MODE_FAST
            )
            .setClassificationMode(
                FaceDetectorOptions.CLASSIFICATION_MODE_ALL
            )
            .build()

        faceDetector = FaceDetection.getClient(options)

        showCameraScreen()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun makeButton(value: String): Button {
        return Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 14f
            setTextColor(white)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(accent)
        }
    }

    private fun showCameraScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(bg)
        }

        val backButton = makeButton("←  BACK TO DASHBOARD")

        backButton.setOnClickListener {
            finish()
        }

        root.addView(
            backButton,
            LinearLayout.LayoutParams(-1, dp(46))
        )

        root.addView(
            makeText("LIVE AVATAR", 25f, white, true).apply {
                setPadding(0, dp(18), 0, dp(4))
            }
        )

        root.addView(
            makeText(
                "Real-time human face tracking",
                13f,
                muted
            ).apply {
                setPadding(0, 0, 0, dp(12))
            }
        )

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode =
                PreviewView.ImplementationMode.COMPATIBLE
            setBackgroundColor(Color.BLACK)
        }

        root.addView(
            previewView,
            LinearLayout.LayoutParams(
                -1,
                0,
                1f
            ).apply {
                bottomMargin = dp(12)
            }
        )

        val trackingCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(22, 28, 49))
                cornerRadius = dp(16).toFloat()
            }
        }

        statusText = makeText(
            "Waiting for camera...",
            13f,
            accent,
            true
        )

        trackingText = makeText(
            "Face: Not detected\nHead: --\nEyes: --\nExpression: --",
            12f,
            white
        ).apply {
            setPadding(0, dp(9), 0, 0)
        }

        trackingCard.addView(statusText)
        trackingCard.addView(trackingText)

        root.addView(
            trackingCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(12)
            }
        )

        cameraButton = makeButton("START FRONT CAMERA")

        cameraButton.setOnClickListener {
            requestCameraAccess()
        }

        root.addView(
            cameraButton,
            LinearLayout.LayoutParams(-1, dp(50))
        )

        root.addView(
            makeText(
                "On-device face tracking • Avatar animation comes next",
                10f,
                muted
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(3))
            }
        )

        setContentView(root)
        requestCameraAccess()
    }

    private fun requestCameraAccess() {
        val permission = Manifest.permission.CAMERA

        if (
            ContextCompat.checkSelfPermission(
                this,
                permission
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            statusText.text = "Please allow camera access."
            cameraButton.isEnabled = false
            cameraPermissionLauncher.launch(permission)
        }
    }

    private fun startCamera() {
        statusText.text = "Connecting camera and face detector..."
        cameraButton.isEnabled = false
        cameraButton.text = "CONNECTING..."

        val cameraFuture =
            ProcessCameraProvider.getInstance(this)

        cameraFuture.addListener({
            try {
                val provider = cameraFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(
                    previewView.surfaceProvider
                )

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(
                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                    )
                    .build()

                imageAnalysis = analysis

                analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    analyzeFace(imageProxy)
                }

                provider.unbindAll()

                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    analysis
                )

                statusText.text = "Camera connected. Looking for your face..."
                cameraButton.text = "FACE TRACKING ACTIVE"

            } catch (error: Exception) {
                statusText.text =
                    "Camera error: ${error.message ?: "Please try again."}"

                cameraButton.text = "TRY AGAIN"
                cameraButton.isEnabled = true
            }

        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyzeFace(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image

        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(
            mediaImage,
            imageProxy.imageInfo.rotationDegrees
        )

        faceDetector.process(inputImage)
            .addOnSuccessListener(
                ContextCompat.getMainExecutor(this)
            ) { faces ->
                updateTracking(faces)
            }
            .addOnFailureListener(
                ContextCompat.getMainExecutor(this)
            ) {
                statusText.text = "Face detection is having trouble."
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun updateTracking(faces: List<Face>) {
        if (faces.isEmpty()) {
            statusText.text = "Searching for your face..."
            trackingText.text =
                "Face: Not detected\nHead: --\nEyes: --\nExpression: --"
            return
        }

        val face = faces[0]

        val yaw = face.headEulerAngleY
        val pitch = face.headEulerAngleX
        val roll = face.headEulerAngleZ

        val leftEye = face.leftEyeOpenProbability
        val rightEye = face.rightEyeOpenProbability
        val smile = face.smilingProbability

        val eyeText = if (leftEye != null && rightEye != null) {
            "Left ${percent(leftEye)} • Right ${percent(rightEye)}"
        } else {
            "Measuring..."
        }

        val expressionText = if (smile != null) {
            if (smile > 0.65f) {
                "Smiling"
            } else {
                "Neutral / relaxed"
            } + " (${percent(smile)})"
        } else {
            "Measuring..."
        }

        statusText.text = "FACE DETECTED • TRACKING ACTIVE"

        trackingText.text = String.format(
            Locale.US,
            "Head: Left/Right %.0f° • Up/Down %.0f° • Tilt %.0f°\nEyes: %s\nExpression: %s",
            yaw,
            pitch,
            roll,
            eyeText,
            expressionText
        )
    }

    private fun percent(value: Float): String {
        return "${(value * 100).toInt().coerceIn(0, 100)}%"
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        imageAnalysis?.clearAnalyzer()
        faceDetector.close()
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
