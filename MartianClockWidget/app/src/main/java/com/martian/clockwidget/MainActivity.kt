package com.martian.clockwidget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Visible launcher app showing the live Mars Prime Meridian (Airy-0 / MTC) clock
 * and a one-tap button to pin the transparent widget to the Home Screen.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var clockView: MartianClockView
    private lateinit var readoutText: TextView
    private lateinit var leapToggleBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0F261B"))
            setPadding(dp(20), dp(36), dp(20), dp(28))
        }

        val title = TextView(this).apply {
            text = "MARTIAN CLOCK · PRIME MERIDIAN"
            setTextColor(Color.parseColor("#E0B25A"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        }

        readoutText = TextView(this).apply {
            setTextColor(Color.parseColor("#EEF8E3"))
            textSize = 14f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(16))
        }

        clockView = MartianClockView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            onStateTick = { state ->
                val text = if (state.inLeapChrone) {
                    "Sol ${state.solNumber} · LEAP CHRONE +${state.displaySecond.toString().padStart(3, '0')}s"
                } else {
                    val p = state.parts
                    "Sol ${state.solNumber} · ${p.archon.toString().padStart(2, '0')}:${p.chrone}:${p.second.toString().padStart(3, '0')} · ${state.date.monthName} ${state.date.solOfMonth}"
                }
                if (readoutText.text != text) {
                    readoutText.text = text
                }
            }
        }

        val pinButton = styledButton(getString(R.string.pin_widget), "#3BBF77", "#0F261B").apply {
            setOnClickListener { requestPinWidget() }
        }

        leapToggleBtn = styledButton(getString(R.string.toggle_leap_preview), "#173828", "#F5D996").apply {
            setOnClickListener {
                clockView.previewLeapChrone = !clockView.previewLeapChrone
                text = if (clockView.previewLeapChrone) {
                    getString(R.string.toggle_live_mode)
                } else {
                    getString(R.string.toggle_leap_preview)
                }
            }
        }

        root.addView(title)
        root.addView(readoutText)
        root.addView(clockView)
        root.addView(pinButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
            topMargin = dp(18)
        })
        root.addView(leapToggleBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
            topMargin = dp(10)
        })

        setContentView(root)
    }

    private fun styledButton(label: String, bgHex: String, fgHex: String): Button {
        val density = resources.displayMetrics.density
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.parseColor(fgHex))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 14f * density
                setStroke((1f * density).toInt(), Color.parseColor("#66E0B25A"))
            }
        }
    }

    private fun requestPinWidget() {
        val mgr = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, MartianClockWidgetProvider::class.java)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(provider, null, null)
        } else {
            Toast.makeText(
                this,
                "Long-press your Home Screen → Widgets → Martian Clock",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
