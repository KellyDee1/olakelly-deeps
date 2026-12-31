
package com.olakelly.deeps

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.widget.*
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread
import android.content.Intent

class MainActivity : FragmentActivity() {

    private val api = "https://olakelly-deeps.archleevibez.workers.dev"

    private val bg = Color.rgb(9, 12, 27)
    private val panel = Color.rgb(22, 28, 49)
    private val white = Color.WHITE
    private val muted = Color.rgb(164, 175, 198)
    private val accent = Color.rgb(139, 113, 255)
    private val purple = Color.rgb(49, 38, 100)
    private val border = Color.rgb(48, 53, 79)

    private val prefs by lazy {
        getSharedPreferences("deeps_session", MODE_PRIVATE)
    }

    private var sessionCookie: String?
        get() = prefs.getString("cookie", null)
        set(value) {
            prefs.edit().putString("cookie", value).apply()
        }

    private var username = ""
    private var userRole = "user"

    private var appReady = false
    private var needsUnlock = false
    private var lockPromptShown = false
    private var signingOut = false

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        needsUnlock = !sessionCookie.isNullOrBlank()
        checkSession()
    }

    override fun onStart() {
        super.onStart()
        if (appReady && needsUnlock && !signingOut) {
            showLockScreen()
        }
    }

    override fun onStop() {
        super.onStop()
        if (appReady && !sessionCookie.isNullOrBlank() && !signingOut) {
            needsUnlock = true
            lockPromptShown = false
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!sessionCookie.isNullOrBlank() && appReady) {
            needsUnlock = true
            lockPromptShown = false
            moveTaskToBack(true)
        } else {
            super.onBackPressed()
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(
        color: Int,
        radius: Int = 18,
        stroke: Int = Color.TRANSPARENT
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) {
                setStroke(dp(1), stroke)
            }
        }
    }

    private fun gradientBackground(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.rgb(48, 38, 103),
                Color.rgb(25, 28, 63),
                Color.rgb(18, 25, 47)
            )
        ).apply {
            cornerRadius = dp(24).toFloat()
        }
    }

    private fun text(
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

    private fun deviceId(): String {
        val androidId = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ANDROID_ID
        )

        return androidId ?: prefs.getString("device_id", null)
            ?: UUID.randomUUID().toString().also {
                prefs.edit().putString("device_id", it).apply()
            }
    }

    private fun request(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        cookie: String? = null
    ): JSONObject {
        val connection =
            URL("$api$path").openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Accept", "application/json")

            if (cookie != null) {
                connection.setRequestProperty("Cookie", cookie)
            }

            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type",
                    "application/json"
                )
                connection.outputStream.use {
                    it.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }

            val status = connection.responseCode
            val stream = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader()?.use {
                it.readText()
            } ?: "{}"

            if (status !in 200..299) {
                val message = try {
                    JSONObject(response).optString(
                        "error",
                        "Request failed ($status)"
                    )
                } catch (_: Exception) {
                    "Request failed ($status)"
                }
                throw Exception(message)
            }

            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun checkSession() {
        val cookie = sessionCookie

        if (cookie.isNullOrBlank()) {
            appReady = true
            showLogin()
            return
        }

        thread {
            try {
                val result = request("/api/me", cookie = cookie)
                val user = result.optJSONObject("user")
                    ?: throw Exception("Session expired")

                username = user.optString("username", "User")
                userRole = user.optString("role", "user")

                runOnUiThread {
                    appReady = true
                    if (needsUnlock) showLockScreen()
                    else showDashboard()
                }
            } catch (_: Exception) {
                sessionCookie = null
                runOnUiThread {
                    appReady = true
                    needsUnlock = false
                    showLogin()
                }
            }
        }
    }

    private fun showLogin() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(bg)
        }

        val brand = text("OLAKELLY DEEPS", 28f, white, true).apply {
            gravity = Gravity.CENTER
        }

        val subtitle = text(
            "YOUR PRIVATE AI IDENTITY PLATFORM",
            11f,
            accent,
            true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(9), 0, dp(38))
        }

        val heading = text("Welcome back", 25f, white, true)

        val description = text(
            "Sign in to continue to your private workspace.",
            14f,
            muted
        ).apply {
            setPadding(0, dp(8), 0, dp(22))
        }

        val usernameInput = EditText(this).apply {
            hint = "Username"
            setSingleLine(true)
            textSize = 16f
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(panel, 14)
        }

        val passwordInput = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            textSize = 16f
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(panel, 14)
        }

        val passwordRow = createPasswordRow(passwordInput)

        val message = text("", 13f, Color.rgb(255, 110, 110))

        val loginButton = Button(this).apply {
            text = "SIGN IN"
            isAllCaps = false
            textSize = 15f
            setTextColor(white)
            background = rounded(accent, 15)
        }

        root.addView(brand)
        root.addView(subtitle)
        root.addView(heading)
        root.addView(description)

        root.addView(
            usernameInput,
            LinearLayout.LayoutParams(
                -1, dp(55)
            ).apply { bottomMargin = dp(14) }
        )

        root.addView(
            passwordRow,
            LinearLayout.LayoutParams(-1, dp(55))
        )

        root.addView(message)

        root.addView(
            loginButton,
            LinearLayout.LayoutParams(-1, dp(55)).apply {
                topMargin = dp(18)
            }
        )

        loginButton.setOnClickListener {
            val name = usernameInput.text.toString().trim()
            val password = passwordInput.text.toString()

            if (name.isBlank() || password.isBlank()) {
                message.text = "Enter your username and password."
                return@setOnClickListener
            }

            loginButton.isEnabled = false
            loginButton.text = "Signing in..."
            message.text = ""

            authenticate(name, password) { error ->
                if (error == null) {
                    needsUnlock = false
                    appReady = true
                    showDashboard()
                } else {
                    message.text = error
                    loginButton.isEnabled = true
                    loginButton.text = "SIGN IN"
                }
            }
        }

        setContentView(root)
    }

    private fun authenticate(
        name: String,
        password: String,
        callback: (String?) -> Unit
    ) {
        thread {
            try {
                val body = JSONObject().apply {
                    put("username", name)
                    put("password", password)
                    put("deviceId", deviceId())
                }

                val connection =
                    URL("$api/api/login").openConnection() as HttpURLConnection

                val result: JSONObject
                var receivedCookie: String? = null

                try {
                    connection.requestMethod = "POST"
                    connection.connectTimeout = 15000
                    connection.readTimeout = 15000
                    connection.doOutput = true

                    connection.setRequestProperty(
                        "Content-Type",
                        "application/json"
                    )
                    connection.setRequestProperty(
                        "Accept",
                        "application/json"
                    )

                    connection.outputStream.use {
                        it.write(body.toString().toByteArray())
                    }

                    val status = connection.responseCode
                    receivedCookie = connection.getHeaderField("Set-Cookie")
                        ?.substringBefore(";")

                    val stream = if (status in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }

                    val response = stream?.bufferedReader()?.use {
                        it.readText()
                    } ?: "{}"

                    if (status !in 200..299) {
                        throw Exception(
                            JSONObject(response).optString(
                                "error",
                                "Sign-in failed ($status)"
                            )
                        )
                    }

                    result = JSONObject(response)
                } finally {
                    connection.disconnect()
                }

                if (receivedCookie.isNullOrBlank()) {
                    throw Exception("The server did not return a login session.")
                }

                val user = result.optJSONObject("user")
                    ?: throw Exception("Account information was not returned.")

                sessionCookie = receivedCookie
                username = user.optString("username", name)
                userRole = user.optString("role", "user")

                runOnUiThread { callback(null) }
            } catch (error: Exception) {
                runOnUiThread {
                    callback(error.message ?: "Unable to sign in.")
                }
            }
        }
    }

    private fun createPasswordRow(passwordInput: EditText): LinearLayout {
        var passwordVisible = false

        val eyeButton = TextView(this).apply {
            text = "👁"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(white)
            setPadding(dp(12), 0, dp(12), 0)
            isClickable = true
            isFocusable = true
        }

        eyeButton.setOnClickListener {
            passwordVisible = !passwordVisible
            val cursor = passwordInput.selectionStart

            passwordInput.inputType = if (passwordVisible) {
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
            }

            passwordInput.setSelection(
                cursor.coerceIn(0, passwordInput.text.length)
            )

            eyeButton.text = if (passwordVisible) "🙈" else "👁"
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(panel, 14)

            addView(
                passwordInput,
                LinearLayout.LayoutParams(0, -1, 1f)
            )
            addView(eyeButton, LinearLayout.LayoutParams(dp(55), -1))
        }
    }

    private fun showLockScreen() {
        if (sessionCookie.isNullOrBlank()) {
            showLogin()
            return
        }

        lockPromptShown = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            setBackgroundColor(bg)
        }

        root.addView(
            text("OLAKELLY DEEPS", 27f, white, true).apply {
                gravity = Gravity.CENTER
            }
        )

        root.addView(
            text("🔒", 48f, white).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(35), 0, dp(18))
            }
        )

        root.addView(
            text("App Locked", 25f, white, true).apply {
                gravity = Gravity.CENTER
            }
        )

        root.addView(
            text(
                "Welcome back, $username.\nAuthenticate to continue.",
                14f,
                muted
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(30))
            }
        )

        val biometricButton = Button(this).apply {
            text = "UNLOCK WITH BIOMETRICS"
            isAllCaps = false
            setTextColor(white)
            background = rounded(accent, 15)
        }

        val passwordButton = Button(this).apply {
            text = "USE PASSWORD INSTEAD"
            isAllCaps = false
            setTextColor(white)
            background = rounded(panel, 15)
        }

        val biometricAvailable =
            BiometricManager.from(this).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) == BiometricManager.BIOMETRIC_SUCCESS

        biometricButton.isEnabled = biometricAvailable

        if (!biometricAvailable) {
            biometricButton.text = "BIOMETRICS NOT AVAILABLE"
            biometricButton.alpha = 0.5f
        }

        root.addView(
            biometricButton,
            LinearLayout.LayoutParams(-1, dp(54))
        )

        root.addView(
            passwordButton,
            LinearLayout.LayoutParams(-1, dp(54)).apply {
                topMargin = dp(12)
            }
        )

        biometricButton.setOnClickListener { launchBiometricPrompt() }
        passwordButton.setOnClickListener { showPasswordLock() }

        setContentView(root)

        if (biometricAvailable) {
            mainHandler.postDelayed({
                if (needsUnlock && !isFinishing) {
                    launchBiometricPrompt()
                }
            }, 400)
        } else {
            showPasswordLock()
        }
    }

    private fun launchBiometricPrompt() {
        if (!needsUnlock || lockPromptShown) return

        val manager = BiometricManager.from(this)

        if (
            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) != BiometricManager.BIOMETRIC_SUCCESS
        ) {
            showPasswordLock()
            return
        }

        lockPromptShown = true

        val executor = ContextCompat.getMainExecutor(this)

        val biometricPrompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {

                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    super.onAuthenticationSucceeded(result)
                    lockPromptShown = false
                    needsUnlock = false
                    showDashboard()
                }

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence
                ) {
                    super.onAuthenticationError(errorCode, errString)
                    lockPromptShown = false

                    if (
                        errorCode ==
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        showPasswordLock()
                    } else if (needsUnlock) {
                        Toast.makeText(
                            this@MainActivity,
                            errString,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    Toast.makeText(
                        this@MainActivity,
                        "Biometric not recognised. Try again.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock OLAKELLY DEEPS")
            .setSubtitle("Verify your fingerprint or supported biometric")
            .setNegativeButtonText("Use password")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    private fun showPasswordLock() {
        lockPromptShown = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(25), dp(25), dp(25), dp(25))
            setBackgroundColor(bg)
        }

        root.addView(
            text("OLAKELLY DEEPS", 26f, white, true).apply {
                gravity = Gravity.CENTER
            }
        )

        root.addView(
            text("Unlock your account", 24f, white, true).apply {
                setPadding(0, dp(25), 0, dp(10))
            }
        )

        root.addView(
            text(
                "Enter your account password to continue.",
                14f,
                muted
            ).apply {
                setPadding(0, 0, 0, dp(20))
            }
        )

        root.addView(
            text("Account: $username", 15f, muted).apply {
                setPadding(0, 0, 0, dp(15))
            }
        )

        val passwordInput = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            textSize = 16f
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = rounded(panel, 14)
        }

        val message = text("", 13f, Color.rgb(255, 110, 110))
        val unlockButton = Button(this).apply {
            text = "UNLOCK"
            isAllCaps = false
            setTextColor(white)
            background = rounded(accent, 15)
        }

        root.addView(
            createPasswordRow(passwordInput),
            LinearLayout.LayoutParams(-1, dp(54))
        )

        root.addView(message)

        root.addView(
            unlockButton,
            LinearLayout.LayoutParams(-1, dp(54)).apply {
                topMargin = dp(12)
            }
        )

        unlockButton.setOnClickListener {
            val password = passwordInput.text.toString()

            if (password.isBlank()) {
                message.text = "Enter your password."
                return@setOnClickListener
            }

            unlockButton.isEnabled = false
            unlockButton.text = "Checking..."

            authenticate(username, password) { error ->
                if (error == null) {
                    needsUnlock = false
                    showDashboard()
                } else {
                    message.text = error
                    unlockButton.isEnabled = true
                    unlockButton.text = "UNLOCK"
                }
            }
        }

        setContentView(root)
    }

    // PREMIUM DASHBOARD

    private fun showDashboard() {
        needsUnlock = false
        lockPromptShown = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(30), dp(20), dp(25))
        }

        // BRAND HEADER

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brandColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        brandColumn.addView(
            text("OLAKELLY", 23f, white, true)
        )

        brandColumn.addView(
            text("DEEPS  •  AI IDENTITY", 10f, accent, true).apply {
                setPadding(0, dp(3), 0, 0)
            }
        )

        val profile = TextView(this).apply {
            text = "✦"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(white)
            background = rounded(purple, 17)
        }

        header.addView(
            brandColumn,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        header.addView(
            profile,
            LinearLayout.LayoutParams(dp(46), dp(46))
        )

        content.addView(header)

        // WELCOME

        content.addView(
            text("YOUR PRIVATE CREATIVE SPACE", 10f, accent, true).apply {
                setPadding(0, dp(32), 0, dp(9))
            }
        )

        content.addView(
            text("Welcome back,", 26f, white, true)
        )

        content.addView(
            text(username, 25f, accent, true).apply {
                setPadding(0, dp(2), 0, dp(9))
            }
        )

        content.addView(
            text(
                "Your digital identity. Your creative world. Your space.",
                13f,
                muted
            ).apply {
                setPadding(0, 0, 0, dp(25))
            }
        )

        // LIVE AVATAR FEATURE

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            background = gradientBackground()
            isClickable = true
            isFocusable = true
        }

        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val heroLabel = text("YOUR FEATURED EXPERIENCE", 10f, Color.WHITE, true)

        val liveBadge = TextView(this).apply {
            text = "✦ FEATURED"
            textSize = 9f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(9), dp(6), dp(9), dp(6))
            background = rounded(Color.rgb(105, 78, 185), 20)
        }

        heroTop.addView(
            heroLabel,
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        heroTop.addView(liveBadge)
        hero.addView(heroTop)

        hero.addView(
            text("◉", 43f, Color.WHITE, true).apply {
                setPadding(0, dp(19), 0, dp(5))
            }
        )

        hero.addView(
            text("LIVE AVATAR", 24f, Color.WHITE, true)
        )

        hero.addView(
            text(
                "Bring your digital identity to life with real-time face tracking and avatar experiences.",
                13f,
                Color.rgb(222, 216, 255)
            ).apply {
                setPadding(0, dp(9), 0, dp(17))
            }
        )

        val explore = TextView(this).apply {
            text = "EXPLORE LIVE AVATAR     →"
            textSize = 12f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, dp(5))
        }

        hero.addView(explore)

        hero.setOnClickListener {
            openFeature(
                "LIVE AVATAR",
                "Your real-time AI avatar workspace"
            )
        }

        content.addView(
            hero,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(29)
            }
        )

        // STUDIO SECTION

        content.addView(
            text("YOUR STUDIOS", 19f, white, true)
        )

        content.addView(
            text(
                "Everything you need to create and manage your identity.",
                12f,
                muted
            ).apply {
                setPadding(0, dp(6), 0, dp(17))
            }
        )

        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        addFeatureRow(
            grid,
            "👤",
            "IDENTITY STUDIO",
            "Your digital identity",
            "IDENTITY",
            "Create and manage your digital identity"
        )

        // NEW AVATAR STUDIO TILE

        addFeatureRow(
            grid,
            "👤",
            "AVATAR STUDIO",
            "Choose or upload a human avatar",
            "AVATAR",
            "Choose or upload your digital human avatar"
        )

        addFeatureRow(
            grid,
            "✧",
            "AI IMAGE STUDIO",
            "Turn ideas into images",
            "IMAGES",
            "Create images from your ideas"
        )

        addFeatureRow(
            grid,
            "▶",
            "AI VIDEO STUDIO",
            "Bring your ideas to video",
            "VIDEOS",
            "Create videos using your identity"
        )

        addFeatureRow(
            grid,
            "✦",
            "ANIMATION STUDIO",
            "Explore animated projects",
            "ANIMATION",
            "Explore animated avatar projects"
        )

        addFeatureRow(
            grid,
            "▣",
            "MY PROJECTS",
            "Your creative library",
            "PROJECTS",
            "Access your saved creative projects"
        )

        if (userRole == "admin") {
            addFeatureRow(
                grid,
                "⚙",
                "ADMINISTRATION",
                "Manage accounts and access",
                "ADMIN",
                "Manage accounts and user access"
            )
        }

        content.addView(grid)

        // ACCOUNT SECTION

        content.addView(
            text("YOUR ACCOUNT", 17f, white, true).apply {
                setPadding(0, dp(25), 0, dp(12))
            }
        )

        val accountCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(panel, 18, border)
        }

        accountCard.addView(
            text("SIGNED IN AS", 10f, accent, true)
        )

        accountCard.addView(
            text(username, 16f, white, true).apply {
                setPadding(0, dp(6), 0, dp(4))
            }
        )

        accountCard.addView(
            text(
                if (userRole == "admin") "Administrator account"
                else "Private user account",
                12f,
                muted
            )
        )

        content.addView(accountCard)

        val logout = Button(this).apply {
            text = "SIGN OUT"
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.rgb(255, 190, 200))
            background = rounded(Color.rgb(76, 34, 58), 15)
            setOnClickListener { signOut() }
        }

        content.addView(
            logout,
            LinearLayout.LayoutParams(-1, dp(52)).apply {
                topMargin = dp(17)
            }
        )

        content.addView(
            text("OLAKELLY DEEPS", 12f, muted, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(28), 0, dp(4))
            }
        )

        content.addView(
            text("YOUR IDENTITY. YOUR WORLD.", 9f, muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(8))
            }
        )

        scroll.addView(content)
        root.addView(scroll)

        setContentView(root)
    }

    private fun addFeatureRow(
        parent: LinearLayout,
        icon: String,
        heading: String,
        description: String,
        category: String,
        destination: String
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(panel, 18, border)
            isClickable = true
            isFocusable = true
        }

        val iconBox = TextView(this).apply {
            text = icon
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(purple, 15)
        }

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), 0, dp(5), 0)
        }

        details.addView(
            text(heading, 13f, white, true)
        )

        details.addView(
            text(description, 11f, muted).apply {
                setPadding(0, dp(5), 0, 0)
            }
        )

        val arrow = text("›", 27f, accent, true).apply {
            gravity = Gravity.CENTER
        }

        card.addView(
            iconBox,
            LinearLayout.LayoutParams(dp(48), dp(48))
        )

        card.addView(
            details,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        card.addView(
            arrow,
            LinearLayout.LayoutParams(dp(24), dp(40))
        )

        card.setOnClickListener {
            openFeature(heading, destination)
        }

        parent.addView(
            card,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(11)
            }
        )
    }

    // FEATURE NAVIGATION

    private fun openFeature(
        heading: String,
        description: String
    ) {
        when {
            heading.equals("LIVE AVATAR", ignoreCase = true) -> {
                startActivity(
                    Intent(this, LiveAvatarActivity::class.java)
                )
            }

            heading.equals("AVATAR STUDIO", ignoreCase = true) ||
            heading.equals("IDENTITY STUDIO", ignoreCase = true) -> {
                startActivity(
                    Intent(this, AvatarStudioActivity::class.java)
                )
            }

            else -> {
                Toast.makeText(
                    this,
                    "$heading workspace is coming next.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun signOut() {
        signingOut = true

        val cookie = sessionCookie
        sessionCookie = null

        needsUnlock = false
        appReady = false
        username = ""
        userRole = "user"

        showLogin()

        thread {
            try {
                if (!cookie.isNullOrBlank()) {
                    request(
                        "/api/logout",
                        method = "POST",
                        cookie = cookie
                    )
                }
            } catch (_: Exception) {
            }

            runOnUiThread {
                signingOut = false
            }
        }
    }
}
