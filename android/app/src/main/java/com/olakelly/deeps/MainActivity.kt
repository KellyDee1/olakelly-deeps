package com.olakelly.deeps

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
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

class MainActivity : FragmentActivity() {

    private val api = "https://olakelly-deeps.archleevibez.workers.dev"
    private val bg = Color.rgb(9, 12, 25)
    private val panel = Color.rgb(22, 28, 48)
    private val white = Color.WHITE
    private val muted = Color.rgb(170, 180, 200)
    private val accent = Color.rgb(115, 100, 255)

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

                    if (needsUnlock) {
                        showLockScreen()
                    } else {
                        showDashboard()
                    }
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

        val brand = TextView(this).apply {
            text = "OLAKELLY DEEPS"
            textSize = 27f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "Your private AI identity platform"
            textSize = 14f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(35))
        }

        val heading = TextView(this).apply {
            text = "Welcome back"
            textSize = 23f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }

        val description = TextView(this).apply {
            text = "Sign in to continue to your workspace."
            textSize = 14f
            setTextColor(muted)
            setPadding(0, dp(8), 0, dp(22))
        }

        val usernameInput = EditText(this).apply {
            hint = "Username"
            setSingleLine(true)
            textSize = 16f
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(dp(15), dp(14), dp(15), dp(14))
            setBackgroundColor(panel)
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
            setBackgroundColor(panel)
        }

        val passwordRow = createPasswordRow(passwordInput)

        val message = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(255, 110, 110))
            setPadding(0, dp(12), 0, dp(8))
        }

        val loginButton = Button(this).apply {
            text = "SIGN IN"
            textSize = 15f
            isAllCaps = false
            setTextColor(white)
            setBackgroundColor(accent)
        }

        root.addView(brand)
        root.addView(subtitle)
        root.addView(heading)
        root.addView(description)

        root.addView(
            usernameInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            ).apply {
                bottomMargin = dp(14)
            }
        )

        root.addView(
            passwordRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            )
        )

        root.addView(message)

        root.addView(
            loginButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            ).apply {
                topMargin = dp(15)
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

                runOnUiThread {
                    callback(null)
                }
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
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(white)
            setPadding(dp(12), 0, dp(12), 0)
            contentDescription = "Show password"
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
            eyeButton.contentDescription =
                if (passwordVisible) "Hide password" else "Show password"
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(panel)

            addView(
                passwordInput,
                LinearLayout.LayoutParams(0, dp(54), 1f)
            )

            addView(
                eyeButton,
                LinearLayout.LayoutParams(dp(55), dp(54))
            )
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

        val brand = TextView(this).apply {
            text = "OLAKELLY DEEPS"
            textSize = 26f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val lockIcon = TextView(this).apply {
            text = "🔒"
            textSize = 48f
            gravity = Gravity.CENTER
            setPadding(0, dp(35), 0, dp(18))
        }

        val heading = TextView(this).apply {
            text = "App Locked"
            textSize = 25f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val description = TextView(this).apply {
            text = "Welcome back, $username.\nAuthenticate to continue."
            textSize = 14f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(30))
        }

        val biometricButton = Button(this).apply {
            text = "UNLOCK WITH FINGERPRINT"
            isAllCaps = false
            setTextColor(white)
            setBackgroundColor(accent)
        }

        val passwordButton = Button(this).apply {
            text = "USE PASSWORD INSTEAD"
            isAllCaps = false
            setTextColor(white)
            setBackgroundColor(panel)
        }

        val biometricManager = BiometricManager.from(this)

        val biometricAvailable =
            biometricManager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) == BiometricManager.BIOMETRIC_SUCCESS

        biometricButton.isEnabled = biometricAvailable

        if (!biometricAvailable) {
            biometricButton.text = "FINGERPRINT NOT AVAILABLE"
            biometricButton.alpha = 0.5f
        }

        root.addView(brand)
        root.addView(lockIcon)
        root.addView(heading)
        root.addView(description)

        root.addView(
            biometricButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            )
        )

        root.addView(
            passwordButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            ).apply {
                topMargin = dp(12)
            }
        )

        biometricButton.setOnClickListener {
            launchBiometricPrompt()
        }

        passwordButton.setOnClickListener {
            showPasswordLock()
        }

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
                        "Fingerprint not recognised. Try again.",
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

        val brand = TextView(this).apply {
            text = "OLAKELLY DEEPS"
            textSize = 26f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        val heading = TextView(this).apply {
            text = "Unlock your account"
            textSize = 24f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(25), 0, dp(10))
        }

        val description = TextView(this).apply {
            text = "Enter your account password to continue."
            textSize = 14f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(20))
        }

        val usernameDisplay = TextView(this).apply {
            text = "Account: $username"
            textSize = 15f
            setTextColor(muted)
            setPadding(0, 0, 0, dp(15))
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
            setBackgroundColor(panel)
        }

        val message = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(255, 110, 110))
            setPadding(0, dp(12), 0, dp(8))
        }

        val unlockButton = Button(this).apply {
            text = "UNLOCK"
            isAllCaps = false
            setTextColor(white)
            setBackgroundColor(accent)
        }

        val passwordRow = createPasswordRow(passwordInput)

        root.addView(brand)
        root.addView(heading)
        root.addView(description)
        root.addView(usernameDisplay)

        root.addView(
            passwordRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            )
        )

        root.addView(message)

        root.addView(
            unlockButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
            ).apply {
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

    private fun showDashboard() {
        needsUnlock = false
        lockPromptShown = false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(35), dp(20), dp(30))
        }

        val brand = TextView(this).apply {
            text = "OLAKELLY DEEPS"
            textSize = 26f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }

        content.addView(brand)

        val subtitle = TextView(this).apply {
            text = "Your private AI identity platform"
            textSize = 14f
            setTextColor(muted)
            setPadding(0, dp(6), 0, dp(25))
        }

        content.addView(subtitle)

        val welcome = TextView(this).apply {
            text = "Welcome, $username"
            textSize = 23f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }

        content.addView(welcome)

        val description = TextView(this).apply {
            text = if (userRole == "admin") {
                "Administrator workspace"
            } else {
                "Create your digital identity and explore your AI workspace."
            }
            textSize = 14f
            setTextColor(muted)
            setPadding(0, dp(8), 0, dp(25))
        }

        content.addView(description)

        addFeature(
            content,
            "LIVE AVATAR",
            "Your real-time AI avatar workspace",
            "MAIN FEATURE",
            true
        )

        addFeature(
            content,
            "IDENTITY STUDIO",
            "Create and manage your digital identity",
            "IDENTITY"
        )

        addFeature(
            content,
            "AI IMAGE STUDIO",
            "Create images from your ideas",
            "IMAGES"
        )

        addFeature(
            content,
            "AI VIDEO STUDIO",
            "Create videos using your identity",
            "VIDEOS"
        )

        addFeature(
            content,
            "ANIMATION STUDIO",
            "Explore animated avatar projects",
            "ANIMATION"
        )

        addFeature(
            content,
            "MY PROJECTS",
            "Access your saved creative projects",
            "PROJECTS"
        )

        if (userRole == "admin") {
            addFeature(
                content,
                "ADMINISTRATION",
                "Manage accounts and user access",
                "SUPER ADMIN"
            )
        }

        val logout = Button(this).apply {
            text = "SIGN OUT"
            isAllCaps = false
            setTextColor(white)
            setBackgroundColor(Color.rgb(120, 45, 65))
            setOnClickListener {
                signOut()
            }
        }

        content.addView(
            logout,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply {
                topMargin = dp(15)
            }
        )

        val footer = TextView(this).apply {
            text = "OLAKELLY DEEPS  •  ANDROID"
            textSize = 11f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(30), 0, dp(10))
        }

        content.addView(footer)

        scroll.addView(content)
        root.addView(scroll)

        setContentView(root)
    }

    private fun addFeature(
        parent: LinearLayout,
        heading: String,
        description: String,
        category: String,
        featured: Boolean = false
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(
                if (featured) Color.rgb(39, 34, 82) else panel
            )
            isClickable = true
            isFocusable = true
        }

        val categoryText = TextView(this).apply {
            text = category
            textSize = 10f
            setTextColor(if (featured) accent else muted)
            typeface = Typeface.DEFAULT_BOLD
        }

        val title = TextView(this).apply {
            text = heading
            textSize = 18f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(9), 0, dp(5))
        }

        val detail = TextView(this).apply {
            text = description
            textSize = 13f
            setTextColor(muted)
        }

        card.addView(categoryText)
        card.addView(title)
        card.addView(detail)

        card.setOnClickListener {
            Toast.makeText(
                this,
                "$heading workspace is coming next.",
                Toast.LENGTH_SHORT
            ).show()
        }

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.bottomMargin = dp(14)
        parent.addView(card, params)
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
