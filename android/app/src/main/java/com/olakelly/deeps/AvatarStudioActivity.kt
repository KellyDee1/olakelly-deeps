package com.olakelly.deeps

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity

class AvatarStudioActivity : FragmentActivity() {

    private val bg = Color.rgb(9, 12, 27)
    private val panel = Color.rgb(22, 28, 49)
    private val white = Color.WHITE
    private val muted = Color.rgb(164, 175, 198)
    private val accent = Color.rgb(139, 113, 255)

    private val prefs by lazy {
        getSharedPreferences("deeps_avatar", MODE_PRIVATE)
    }

    private var selectedPhoto: Uri? = null

    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var saveButton: Button

    private val photoPicker =
        registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                try {
                    try {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    } catch (_: Exception) {
                    }

                    displayPhoto(uri)

                } catch (error: Exception) {
                    status.text = "Unable to load this photo. Please try another."

                    Toast.makeText(
                        this,
                        "Could not display this photo.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(
        color: Int,
        radius: Int = 18
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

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

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }
        }
    }

    private fun makeButton(value: String): Button {
        return Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 14f
            setTextColor(white)
            background = rounded(accent, 15)
        }
    }

    private fun decodePhoto(uri: Uri): Bitmap {
        return if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(
                contentResolver,
                uri
            )

            ImageDecoder.decodeBitmap(source)

        } else {
            val stream = contentResolver.openInputStream(uri)
                ?: throw Exception("Unable to open image")

            stream.use {
                BitmapFactory.decodeStream(it)
                    ?: throw Exception("Unable to decode image")
            }
        }
    }

    private fun displayPhoto(uri: Uri) {
        val bitmap = decodePhoto(uri)

        selectedPhoto = uri

        // Remove the placeholder camera icon and colour filter.
        preview.setImageDrawable(null)
        preview.clearColorFilter()

        // Display the actual uploaded photograph.
        preview.scaleType = ImageView.ScaleType.FIT_CENTER
        preview.setBackgroundColor(Color.rgb(34, 39, 61))
        preview.setImageBitmap(bitmap)

        status.text = "Photo loaded successfully."

        saveButton.isEnabled = true
        saveButton.alpha = 1f
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showStudio()
    }

    private fun showStudio() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(20),
                dp(20),
                dp(20),
                dp(28)
            )
        }

        val back = makeButton("←  BACK TO DASHBOARD")

        back.setOnClickListener {
            finish()
        }

        content.addView(
            back,
            LinearLayout.LayoutParams(-1, dp(48))
        )

        content.addView(
            makeText("AVATAR STUDIO", 25f, white, true).apply {
                setPadding(0, dp(27), 0, dp(7))
            }
        )

        content.addView(
            makeText(
                "Create and manage your digital human identity.",
                13f,
                muted
            ).apply {
                setPadding(0, 0, 0, dp(22))
            }
        )

        val photoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(
                dp(16),
                dp(18),
                dp(16),
                dp(18)
            )
            background = rounded(panel)
        }

        photoCard.addView(
            makeText("YOUR PHOTO", 12f, accent, true)
        )

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setBackgroundColor(Color.rgb(34, 39, 61))
            setImageResource(android.R.drawable.ic_menu_camera)
            setColorFilter(muted)
        }

        photoCard.addView(
            preview,
            LinearLayout.LayoutParams(
                dp(210),
                dp(250)
            ).apply {
                topMargin = dp(16)
                bottomMargin = dp(15)
            }
        )

        status = makeText(
            "No photo selected yet.",
            12f,
            muted
        ).apply {
            gravity = Gravity.CENTER
        }

        photoCard.addView(status)
        content.addView(photoCard)

        val uploadButton = makeButton("UPLOAD MY PHOTO")

        uploadButton.setOnClickListener {
            photoPicker.launch(arrayOf("image/*"))
        }

        content.addView(
            uploadButton,
            LinearLayout.LayoutParams(-1, dp(53)).apply {
                topMargin = dp(18)
            }
        )

        saveButton = makeButton("SAVE MY AVATAR")

        saveButton.isEnabled = false
        saveButton.alpha = 0.5f

        saveButton.setOnClickListener {
            saveAvatar()
        }

        content.addView(
            saveButton,
            LinearLayout.LayoutParams(-1, dp(53)).apply {
                topMargin = dp(12)
            }
        )

        content.addView(
            makeText("AVATAR LIBRARY", 19f, white, true).apply {
                setPadding(0, dp(30), 0, dp(8))
            }
        )

        content.addView(
            makeText(
                "Choose from a collection of realistic human avatars. The selectable avatar gallery is the next development stage.",
                13f,
                muted
            )
        )

        content.addView(
            makeText(
                "Your uploaded photo is stored on this device in this version. AI avatar generation and live animation will be connected in later stages.",
                11f,
                muted
            ).apply {
                setPadding(0, dp(20), 0, 0)
            }
        )

        scroll.addView(content)
        root.addView(scroll)

        setContentView(root)

        val savedUri = prefs.getString("avatar_uri", null)

        if (!savedUri.isNullOrBlank()) {
            try {
                displayPhoto(Uri.parse(savedUri))
                status.text = "Your saved avatar is loaded."
            } catch (_: Exception) {
                status.text = "Choose a new photo to create your avatar."
            }
        }
    }

    private fun saveAvatar() {
        val uri = selectedPhoto ?: return

        prefs.edit()
            .putString("avatar_uri", uri.toString())
            .apply()

        status.text = "Your avatar photo has been saved."

        Toast.makeText(
            this,
            "Avatar photo saved successfully!",
            Toast.LENGTH_SHORT
        ).show()
    }
}
