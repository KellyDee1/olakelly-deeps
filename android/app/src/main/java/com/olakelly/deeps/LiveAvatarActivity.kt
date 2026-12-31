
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
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

class LiveAvatarActivity : FragmentActivity() {

    private val bg = Color.rgb(9, 12, 27)
    private val panel = Color.rgb(22, 28, 49)
    private val white = Color.WHITE
    private val muted = Color.rgb(164, 175, 198)
    private val accent = Color.rgb(139, 113, 255)

    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var cameraButton: Button

    private var cameraProvider: ProcessCameraProvider? = null

    private val cameraPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                startCamera()
            } else {
                statusText.text =
                    "Camera permission is needed to start Live Avatar."
                cameraButton.text = "TRY CAMERA PERMISSION AGAIN"
                cameraButton.isEnabled = true
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            LinearLayout.LayoutParams(-1, dp(48))
        )

        root.addView(
            makeText("LIVE AVATAR", 25f, white, true).apply {
                setPadding(0, dp(23), 0, dp(5))
            }
        )

        root.addView(
            makeText(
                "Your real-time camera workspace",
                13f,
                muted
            ).apply {
                setPadding(0, 0, 0, dp(16))
            }
        )

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            setBackgroundColor(Color.BLACK)
        }

        root.addView(
            previewView,
            LinearLayout.LayoutParams(
                -1,
                0,
                1f
            ).apply {
                bottomMargin = dp(16)
            }
        )

        statusText = makeText(
            "Your camera is ready to connect.",
            13f,
            muted
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(12))
        }

        root.addView(statusText)

        cameraButton = makeButton("START FRONT CAMERA")

        cameraButton.setOnClickListener {
            requestCameraAccess()
        }

        root.addView(
            cameraButton,
            LinearLayout.LayoutParams(-1, dp(54))
        )

        root.addView(
            makeText(
                "Camera preview only • AI avatar replacement comes next",
                10f,
                muted
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(15), 0, dp(5))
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
        statusText.text = "Connecting to your front camera..."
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

                provider.unbindAll()

                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview
                )

                statusText.text =
                    "Front camera connected. You are live in preview."

                cameraButton.text = "CAMERA CONNECTED"
                cameraButton.isEnabled = false

            } catch (error: Exception) {
                statusText.text =
                    "Could not start camera: ${error.message ?: "Please try again."}"

                cameraButton.text = "TRY AGAIN"
                cameraButton.isEnabled = true
            }

        }, ContextCompat.getMainExecutor(this))
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        cameraProvider = null
        super.onDestroy()
    }
}
