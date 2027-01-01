package com.olakelly.deeps

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class LiveAvatarActivity : FragmentActivity() {

    private val bg = Color.rgb(9, 12, 27)
    private val panel = Color.rgb(22, 28, 49)
    private val white = Color.WHITE
    private val muted = Color.rgb(164, 175, 198)
    private val accent = Color.rgb(139, 113, 255)

    private lateinit var previewView: PreviewView
    private lateinit var avatarPreview: ImageView
    private lateinit var avatarLabel: TextView
    private lateinit var statusText: TextView
    private lateinit var trackingText: TextView
    private lateinit var cameraButton: Button

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageAnalysis: ImageAnalysis? = null

    private lateinit var cameraExecutor: ExecutorService
    private lateinit var faceDetector: FaceDetector

    private val motionEngine = AvatarMotionEngine()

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
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
            .build()

        faceDetector = FaceDetection.getClient(options)

        showCameraScreen()
        loadSavedAvatar()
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
            if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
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
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            setBackgroundColor(bg)
        }

        val backButton = makeButton("←  BACK TO DASHBOARD")
        backButton.setOnClickListener { finish() }
        root.addView(backButton, LinearLayout.LayoutParams(-1, dp(46)))

        root.addView(
            makeText("LIVE AVATAR", 25f, white, true).apply {
                setPadding(0, dp(18), 0, dp(4))
            }
        )

        root.addView(
            makeText(
                "Your saved photo and facial movement tracking",
                13f,
                muted
            ).apply {
                setPadding(0, 0, 0, dp(14))
            }
        )

        val avatarCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(panel)
                cornerRadius = dp(16).toFloat()
            }
        }

        avatarCard.addView(
            makeText("YOUR SELECTED AVATAR", 12f, accent, true)
        )

        avatarPreview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(34, 39, 61))
            setImageResource(android.R.drawable.ic_menu_camera)
            setColorFilter(muted)
        }

        avatarCard.addView(
            avatarPreview,
            LinearLayout.LayoutParams(-1, dp(220)).apply {
                topMargin = dp(12)
                bottomMargin = dp(10)
            }
        )

        avatarLabel = makeText("Loading your saved photo...", 12f, muted).apply {
            gravity = Gravity.CENTER
        }

        avatarCard.addView(avatarLabel)

        root.addView(
            avatarCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(16)
            }
        )

        root.addView(
            makeText("FRONT CAMERA", 16f, white, true).apply {
                setPadding(0, dp(4), 0, dp(8))
            }
        )

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            setBackgroundColor(Color.BLACK)
        }

        root.addView(
            previewView,
            LinearLayout.LayoutParams(-1, dp(230)).apply {
                bottomMargin = dp(12)
            }
        )

        val trackingCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(panel)
                cornerRadius = dp(16).toFloat()
            }
        }

        statusText = makeText("Waiting for camera...", 13f, accent, true)

        trackingText = makeText(
            "Face: Not detected\nHead: --\nEyes: --\nMouth: --\nFacial points: --",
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
        cameraButton.setOnClickListener { requestCameraAccess() }

        root.addView(cameraButton, LinearLayout.LayoutParams(-1, dp(50)))

        root.addView(
            makeText(
                "Eye preview: cyan and magenta dots show detected eye contours. Yellow marks the face boundary.",
                10f,
                muted
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(3))
            }
        )

        scroll.addView(root)
        setContentView(scroll)

        requestCameraAccess()
    }

    private fun loadSavedAvatar() {
        val prefs = getSharedPreferences("deeps_avatar", MODE_PRIVATE)
        val savedType = prefs.getString("avatar_type", null)

        if (savedType == "photo") {
            val savedPath = prefs.getString("avatar_file_path", null)

            if (!savedPath.isNullOrBlank()) {
                try {
                    val file = File(savedPath)

                    if (file.exists() && file.length() > 0L) {
                        val bitmap = decodeSampledBitmap(file)

                        avatarPreview.clearColorFilter()
                        avatarPreview.setImageBitmap(bitmap)
                        avatarLabel.text = "Checking eye landmarks..."

                        analyzeSavedPhoto(bitmap)
                        return
                    }
                } catch (error: Exception) {
                    avatarLabel.text =
                        "Saved photo file could not be opened: ${error.message}"
                }
            }

            // Compatibility with older saved Gallery URI.
            val savedUri = prefs.getString("avatar_uri", null)

            if (!savedUri.isNullOrBlank()) {
                try {
                    val bitmap = decodeSampledBitmap(Uri.parse(savedUri))

                    avatarPreview.clearColorFilter()
                    avatarPreview.setImageBitmap(bitmap)
                    avatarLabel.text = "Checking eye landmarks..."

                    analyzeSavedPhoto(bitmap)
                    return
                } catch (_: Exception) {
                }
            }

            showNoSavedPhoto(
                "Saved photo is unavailable. Open Avatar Studio and save your photo again."
            )

        } else if (savedType == "library") {
            avatarLabel.text =
                "A library profile is selected. Upload a photo in Avatar Studio to use your own portrait."
        } else {
            showNoSavedPhoto(
                "No uploaded photo found. Choose a photo in Avatar Studio."
            )
        }
    }

    private fun decodeSampledBitmap(file: File): Bitmap {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        BitmapFactory.decodeFile(file.absolutePath, bounds)

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw Exception("Invalid saved image")
        }

        var sample = 1
        val maxDimension = 1200

        while (
            bounds.outWidth / sample > maxDimension ||
            bounds.outHeight / sample > maxDimension
        ) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        return BitmapFactory.decodeFile(file.absolutePath, options)
            ?: throw Exception("Unable to decode saved image")
    }

    private fun decodeSampledBitmap(uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        } ?: throw Exception("Unable to open saved photo")

        var sample = 1
        val maxDimension = 1200

        while (
            bounds.outWidth / sample > maxDimension ||
            bounds.outHeight / sample > maxDimension
        ) {
            sample *= 2
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        return contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw Exception("Unable to decode saved photo")
    }

    private fun analyzeSavedPhoto(bitmap: Bitmap) {
        AvatarEyeAnalyzer.analyze(this, bitmap) { landmarks, error ->
            if (isFinishing || isDestroyed) return@analyze

            if (landmarks != null && landmarks.hasBothEyes) {
                try {
                    val debugBitmap =
                        AvatarEyeDebugRenderer.render(bitmap, landmarks)

                    avatarPreview.setImageBitmap(debugBitmap)
                    avatarLabel.text =
                        "Eye preview ready. Cyan and magenta dots should follow your eyes."
                } catch (renderError: Exception) {
                    avatarLabel.text =
                        "Preview rendering failed: ${renderError.message}"
                }
            } else {
                avatarLabel.text =
                    error ?: "Both eye contours were not detected. Try a clearer front-facing photo."
            }
        }
    }

    private fun showNoSavedPhoto(message: String) {
        avatarPreview.setImageResource(android.R.drawable.ic_menu_camera)
        avatarPreview.setColorFilter(muted)
        avatarLabel.text = message
    }

    private fun requestCameraAccess() {
        val permission = Manifest.permission.CAMERA

        if (
            ContextCompat.checkSelfPermission(this, permission) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            statusText.text = "Please allow camera access."
            cameraButton.isEnabled = false
            cameraPermissionLauncher.launch(permission)
        }
    }

    private fun startCamera() {
        statusText.text = "Connecting camera and facial tracker..."
        cameraButton.isEnabled = false
        cameraButton.text = "CONNECTING..."

        val cameraFuture = ProcessCameraProvider.getInstance(this)

        cameraFuture.addListener({
            try {
                val provider = cameraFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)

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

                statusText.text =
                    "Camera connected. Looking for your face..."
                cameraButton.text = "FACIAL TRACKING ACTIVE"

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
            .addOnSuccessListener(ContextCompat.getMainExecutor(this)) { faces ->
                updateTracking(faces)
            }
            .addOnFailureListener(ContextCompat.getMainExecutor(this)) {
                statusText.text = "Facial tracking encountered an error."
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun updateTracking(faces: List<Face>) {
        if (faces.isEmpty()) {
            motionEngine.reset()
            statusText.text = "Searching for your face..."
            trackingText.text =
                "Face: Not detected\nHead: --\nEyes: --\nMouth: --\nFacial points: --"
            return
        }

        val face = faces[0]

        val yaw = face.headEulerAngleY
        val pitch = face.headEulerAngleX
        val roll = face.headEulerAngleZ

        val leftEye = face.leftEyeOpenProbability
        val rightEye = face.rightEyeOpenProbability
        val smile = face.smilingProbability

        val upperLip = face.getContour(FaceContour.UPPER_LIP_TOP)?.points
        val lowerLip = face.getContour(FaceContour.LOWER_LIP_BOTTOM)?.points

        val mouthRatio =
            if (!upperLip.isNullOrEmpty() && !lowerLip.isNullOrEmpty()) {
                val upperY = upperLip.map { it.y }.average()
                val lowerY = lowerLip.map { it.y }.average()

                (
                    kotlin.math.abs(lowerY - upperY) /
                    face.boundingBox.height().coerceAtLeast(1)
                ).toFloat().coerceIn(0f, 1f)
            } else {
                null
            }

        val motion = motionEngine.update(
            leftEyeOpen = leftEye,
            rightEyeOpen = rightEye,
            mouthOpening = mouthRatio,
            smileProbability = smile,
            yawDegrees = yaw,
            pitchDegrees = pitch,
            rollDegrees = roll
        )

        val eyeText =
            "Left ${percent(motion.leftEyeOpen)} • Right ${percent(motion.rightEyeOpen)}"

        val smileText =
            if (motion.smile > 0.65f) {
                "Smiling (${percent(motion.smile)})"
            } else {
                "Relaxed (${percent(motion.smile)})"
            }

        val mouthText =
            if (mouthRatio != null) {
                "Opening ${percent(motion.mouthOpen)}"
            } else {
                "Measuring..."
            }

        val facialPoints = face.allContours.sumOf { it.points.size }
        val blinkText = if (motion.isBlinking) "Blinking" else "Eyes open"

        statusText.text = "FACE DETECTED • MOTION ENGINE ACTIVE"

        trackingText.text = String.format(
            Locale.US,
            "Head: Left/Right %.2f • Up/Down %.2f • Tilt %.2f\nEyes: %s\nBlink: %s • Count: %d\nExpression: %s\nMouth: %s\nFacial points: %d",
            motion.headYaw,
            motion.headPitch,
            motion.headRoll,
            eyeText,
            blinkText,
            motion.blinkCount,
            smileText,
            mouthText,
            facialPoints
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
