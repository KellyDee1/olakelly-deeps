package com.olakelly.deeps

import android.app.Activity
import android.os.Bundle
import android.provider.Settings
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

class MainActivity : Activity() {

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkSession()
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
        val connection = URL("$api$path").openConnection() as HttpURLConnection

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
                connection.setRequestProperty("Content-Type", "application/json")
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
                    showDashboard()
                }
            } catch (_: Exception) {
                sessionCookie = null
                runOnUiThread {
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

        val passwordRow = LinearLayout(this).apply {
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

            thread {
                try {
                    val body = JSONObject().apply {
                        put("username", name)
                        put("password", password)
                        put("deviceId", deviceId())
                    }

                    val connection = URL("$api/api/login")
                        .openConnection() as HttpURLConnection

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
                        throw Exception(
                            "The server did not return a login session."
                        )
                    }

                    sessionCookie = receivedCookie

                    val user = result.optJSONObject("user")
                        ?: throw Exception(
                            "Account information was not returned."
                        )

                    username = user.optString("username", name)
                    userRole = user.optString("role", "user")

                    runOnUiThread {
                        showDashboard()
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        message.text = error.message ?: "Unable to sign in."
                        loginButton.isEnabled = true
                        loginButton.text = "SIGN IN"
                    }
                }
            }
        }

        setContentView(root)
    }

    private fun showDashboard() {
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
        val cookie = sessionCookie
        sessionCookie = null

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
        }

        username = ""
        userRole = "user"
        showLogin()
    }
}
