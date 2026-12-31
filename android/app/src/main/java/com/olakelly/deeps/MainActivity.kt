package com.olakelly.deeps

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 40, 24, 40)
            setBackgroundColor(Color.rgb(9, 9, 20))
        }

        val title = TextView(this).apply {
            text = "OLAKELLY DEEPS"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val details = TextView(this).apply {
            text = "Android diagnostic screen started successfully."
            textSize = 15f
            setTextColor(Color.LTGRAY)
            setPadding(0, 24, 0, 0)
            gravity = Gravity.CENTER
        }

        layout.addView(title)
        layout.addView(details)

        val scroll = ScrollView(this)
        scroll.addView(layout)

        setContentView(scroll)
    }
}
