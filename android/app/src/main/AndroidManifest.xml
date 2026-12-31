
package com.olakelly.deeps

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val bg = Color.rgb(9, 12, 25)
    private val panel = Color.rgb(22, 28, 48)
    private val white = Color.WHITE
    private val muted = Color.rgb(170, 180, 200)
    private val accent = Color.rgb(115, 100, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showDashboard()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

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
            text = "Welcome back"
            textSize = 23f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }

        content.addView(welcome)

        val description = TextView(this).apply {
            text = "Create your digital identity and explore your AI workspace."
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
}
