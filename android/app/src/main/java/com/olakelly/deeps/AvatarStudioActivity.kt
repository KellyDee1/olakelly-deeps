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
import java.io.File
import java.io.FileOutputStream

class AvatarStudioActivity : FragmentActivity() {

    private val bg = Color.rgb(9, 12, 27)
    private val panel = Color.rgb(22, 28, 49)
    private val white = Color.WHITE
    private val muted = Color.rgb(164, 175, 198)
    private val accent = Color.rgb(139, 113, 255)

    private val prefs by lazy {
        getSharedPreferences("deeps_avatar", MODE_PRIVATE)
    }

    private data class AvatarProfile(
        val id: String,
        val name: String,
        val region: String,
        val description: String
    )

    private val avatars = listOf(
        AvatarProfile("african_man_1", "African Man 1", "African", "Male • Modern casual style"),
        AvatarProfile("african_man_2", "African Man 2", "African", "Male • Smart professional style"),
        AvatarProfile("african_woman_1", "African Woman", "African", "Female • Elegant modern style"),
        AvatarProfile("american_man_1", "American Man 1", "American", "Male • Modern casual style"),
        AvatarProfile("american_man_2", "American Man 2", "American", "Male • Smart professional style"),
        AvatarProfile("american_woman_1", "American Woman", "American", "Female • Elegant modern style")
    )

    private var selectedPhoto: Uri? = null
    private var selectedAvatarId: String? = null

    private lateinit var preview: ImageView
    private lateinit var previewLabel: TextView
    private lateinit var status: TextView
    private lateinit var saveButton: Button
    private lateinit var avatarList: LinearLayout

    private val photoPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    displayPhoto(uri)
                } catch (error: Exception) {
                    status.text = "Unable to load this photo. Please try another."
                    Toast.makeText(this, "Could not display this photo.", Toast.LENGTH_LONG).show()
                }
            }
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18): GradientDrawable {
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
            if (bold) typeface = Typeface.DEFAULT_BOLD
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
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source)
        } else {
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
                    ?: throw Exception("Unable to decode image")
            } ?: throw Exception("Unable to open image")
        }
    }

    private fun displayPhoto(uri: Uri) {
        val bitmap = decodePhoto(uri)

        selectedPhoto = uri
        selectedAvatarId = null

        preview.setImageDrawable(null)
        preview.clearColorFilter()
        preview.scaleType = ImageView.ScaleType.FIT_CENTER
        preview.setBackgroundColor(Color.rgb(34, 39, 61))
        preview.setImageBitmap(bitmap)

        previewLabel.text = "Your uploaded photograph"
        status.text = "Photo loaded successfully."

        saveButton.isEnabled = true
        saveButton.alpha = 1f

        refreshAvatarButtons()
    }

    private fun displaySavedPhoto(file: File) {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            ?: throw Exception("Saved image could not be decoded")

        selectedPhoto = null
        selectedAvatarId = null

        preview.clearColorFilter()
        preview.scaleType = ImageView.ScaleType.FIT_CENTER
        preview.setBackgroundColor(Color.rgb(34, 39, 61))
        preview.setImageBitmap(bitmap)

        previewLabel.text = "Your uploaded photograph"
        status.text = "Your saved photo is loaded."

        saveButton.isEnabled = true
        saveButton.alpha = 1f
    }

    private fun displayLibraryAvatar(avatar: AvatarProfile) {
        selectedPhoto = null
        selectedAvatarId = avatar.id

        preview.clearColorFilter()
        preview.setImageResource(android.R.drawable.ic_menu_myplaces)
        preview.setColorFilter(accent)
        preview.scaleType = ImageView.ScaleType.CENTER_INSIDE
        preview.setBackgroundColor(Color.rgb(34, 39, 61))

        previewLabel.text =
            "${avatar.name}\n${avatar.region} • ${avatar.description}\nPortrait image will be added to the library."

        status.text = "${avatar.name} selected. Save to keep this choice."

        saveButton.isEnabled = true
        saveButton.alpha = 1f

        refreshAvatarButtons()
    }

    private fun refreshAvatarButtons() {
        if (!::avatarList.isInitialized) return

        for (i in 0 until avatarList.childCount) {
            val button = avatarList.getChildAt(i) as? Button ?: continue
            val avatar = avatars.getOrNull(i) ?: continue
            val isSelected = selectedAvatarId == avatar.id

            button.background = rounded(if (isSelected) accent else panel, 14)
            button.text = if (isSelected) {
                "✓ ${avatar.name}\n${avatar.region}"
            } else {
                "${avatar.name}\n${avatar.region}"
            }
        }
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
            setPadding(dp(20), dp(20), dp(20), dp(28))
        }

        val back = makeButton("←  BACK TO DASHBOARD")
        back.setOnClickListener { finish() }

        content.addView(back, LinearLayout.LayoutParams(-1, dp(48)))

        content.addView(
            makeText("AVATAR STUDIO", 25f, white, true).apply {
                setPadding(0, dp(27), 0, dp(7))
            }
        )

        content.addView(
            makeText("Create and manage your digital human identity.", 13f, muted).apply {
                setPadding(0, 0, 0, dp(22))
            }
        )

        val photoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(18), dp(16), dp(18))
            background = rounded(panel)
        }

        photoCard.addView(makeText("SELECTED AVATAR PREVIEW", 12f, accent, true))

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setBackgroundColor(Color.rgb(34, 39, 61))
            setImageResource(android.R.drawable.ic_menu_camera)
            setColorFilter(muted)
        }

        photoCard.addView(
            preview,
            LinearLayout.LayoutParams(dp(210), dp(250)).apply {
                topMargin = dp(16)
                bottomMargin = dp(15)
            }
        )

        previewLabel = makeText(
            "Choose an avatar or upload your own photo.",
            12f,
            muted
        ).apply {
            gravity = Gravity.CENTER
        }

        photoCard.addView(previewLabel)

        status = makeText("No avatar selected yet.", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }

        photoCard.addView(status)
        content.addView(photoCard)

        content.addView(
            makeText("HUMAN AVATAR LIBRARY", 19f, white, true).apply {
                setPadding(0, dp(28), 0, dp(8))
            }
        )

        content.addView(
            makeText(
                "Choose from six profiles. African and American options are included.",
                13f,
                muted
            )
        )

        avatarList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        avatars.forEach { avatar ->
            val button = makeButton("${avatar.name}\n${avatar.region}")
            button.gravity = Gravity.CENTER
            button.textSize = 14f
            button.setOnClickListener { displayLibraryAvatar(avatar) }

            avatarList.addView(
                button,
                LinearLayout.LayoutParams(-1, dp(62)).apply {
                    topMargin = dp(9)
                }
            )
        }

        content.addView(avatarList)

        val uploadButton = makeButton("UPLOAD MY PHOTO")
        uploadButton.setOnClickListener {
            photoPicker.launch(arrayOf("image/*"))
        }

        content.addView(
            uploadButton,
            LinearLayout.LayoutParams(-1, dp(53)).apply {
                topMargin = dp(20)
            }
        )

        saveButton = makeButton("SAVE MY AVATAR")
        saveButton.isEnabled = false
        saveButton.alpha = 0.5f
        saveButton.setOnClickListener { saveAvatar() }

        content.addView(
            saveButton,
            LinearLayout.LayoutParams(-1, dp(53)).apply {
                topMargin = dp(12)
            }
        )

        content.addView(
            makeText(
                "Your chosen profile or uploaded photo is saved on this device. Photorealistic portrait assets and live animation will be added in later development stages.",
                11f,
                muted
            ).apply {
                setPadding(0, dp(22), 0, 0)
            }
        )

        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)

        loadSavedAvatar()
    }

    private fun loadSavedAvatar() {
        val savedType = prefs.getString("avatar_type", null)

        if (savedType == "photo") {
            val savedPath = prefs.getString("avatar_file_path", null)

            if (!savedPath.isNullOrBlank()) {
                try {
                    val file = File(savedPath)
                    if (file.exists() && file.length() > 0) {
                        displaySavedPhoto(file)
                        return
                    }
                } catch (_: Exception) {
                }
            }

            // Compatibility with older saved Gallery URI.
            val savedUri = prefs.getString("avatar_uri", null)
            if (!savedUri.isNullOrBlank()) {
                try {
                    displayPhoto(Uri.parse(savedUri))
                    status.text = "Old saved photo loaded. Save again to secure it."
                    return
                } catch (_: Exception) {
                }
            }

            status.text = "Choose your photo again to save it securely."
        }

        if (savedType == "library") {
            val savedId = prefs.getString("avatar_library_id", null)
            val avatar = avatars.find { it.id == savedId }

            if (avatar != null) {
                displayLibraryAvatar(avatar)
                status.text = "Your saved avatar selection is loaded."
                return
            }
        }
    }

    private fun saveAvatar() {
        val photo = selectedPhoto
        val avatarId = selectedAvatarId

        if (photo != null) {
            try {
                val destination = File(filesDir, "avatar_profile.jpg")
                val temporary = File(filesDir, "avatar_profile.tmp")

                contentResolver.openInputStream(photo)?.use { input ->
                    FileOutputStream(temporary).use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                } ?: throw Exception("Could not read the selected photo")

                if (!temporary.exists() || temporary.length() == 0L) {
                    throw Exception("The photo copy is empty")
                }

                if (destination.exists()) destination.delete()

                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }

                prefs.edit()
                    .putString("avatar_type", "photo")
                    .putString("avatar_file_path", destination.absolutePath)
                    .putString("avatar_uri", photo.toString())
                    .remove("avatar_library_id")
                    .apply()

                status.text = "Your photo is safely saved inside the app."

                Toast.makeText(
                    this,
                    "Avatar saved successfully!",
                    Toast.LENGTH_SHORT
                ).show()

            } catch (error: Exception) {
                status.text = "Photo save failed: ${error.message}"
                Toast.makeText(
                    this,
                    "Could not save photo. Please try again.",
                    Toast.LENGTH_LONG
                ).show()
            }

        } else if (avatarId != null) {
            prefs.edit()
                .putString("avatar_type", "library")
                .putString("avatar_library_id", avatarId)
                .remove("avatar_file_path")
                .apply()

            val avatar = avatars.find { it.id == avatarId }
            status.text = "${avatar?.name ?: "Avatar"} has been saved."

            Toast.makeText(
                this,
                "Avatar saved successfully!",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
