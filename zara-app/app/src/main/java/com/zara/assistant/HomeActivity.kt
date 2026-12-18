package com.zara.assistant

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

class HomeActivity : Activity() {
    private val purple = Color.rgb(174, 92, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(5, 4, 7)
        window.navigationBarColor = Color.rgb(5, 4, 7)
        window.decorView.systemUiVisibility = 0

        val root = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(13, 8, 20), Color.rgb(5, 4, 7), Color.BLACK)
            )
        }

        val settings = TextView(this).apply {
            text = "⚙"
            textSize = 23f
            setTextColor(Color.rgb(190, 160, 220))
            gravity = Gravity.CENTER
            contentDescription = "Настройки"
            setOnClickListener {
                AlertDialog.Builder(this@HomeActivity)
                    .setTitle("Настройки Zara")
                    .setMessage("Настройки появятся в следующих версиях.")
                    .setPositiveButton("Понятно", null)
                    .show()
            }
        }
        val settingsParams = FrameLayout.LayoutParams(dp(52), dp(52), Gravity.TOP or Gravity.END)
        settingsParams.setMargins(0, dp(18), dp(14), 0)
        root.addView(settings, settingsParams)

        val halo = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(24, 174, 92, 255))
            }
            elevation = dp(8).toFloat()
        }
        val haloParams = FrameLayout.LayoutParams(dp(230), dp(230), Gravity.CENTER)
        haloParams.bottomMargin = dp(24)
        root.addView(halo, haloParams)

        val logo = TextView(this).apply {
            text = "Z"
            textSize = 154f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.rgb(195, 126, 255))
            gravity = Gravity.CENTER
            setShadowLayer(34f, 0f, 0f, Color.rgb(139, 45, 255))
        }
        val logoParams = FrameLayout.LayoutParams(dp(250), dp(250), Gravity.CENTER)
        logoParams.bottomMargin = dp(30)
        root.addView(logo, logoParams)

        val status = TextView(this).apply {
            text = "ЗАРА ГОТОВА"
            textSize = 13f
            letterSpacing = 0.22f
            setTextColor(Color.rgb(177, 153, 196))
            gravity = Gravity.CENTER
        }
        val statusParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, dp(40), Gravity.CENTER
        )
        statusParams.topMargin = dp(235)
        root.addView(status, statusParams)

        setContentView(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
