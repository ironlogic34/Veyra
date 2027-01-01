package com.ironlogic.veyra

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.ironlogic.veyra.data.CrashLog

/**
 * Shown after a crash. It runs in its own process and uses plain views, so that it still opens
 * when the app itself cannot start.
 */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
            setBackgroundColor(Color.rgb(10, 11, 16))
        }
        column.addView(
            TextView(this).apply {
                text = "Veyra crashed"
                textSize = 22f
                setTextColor(Color.WHITE)
            },
        )
        fun button(label: String, onClick: () -> Unit) = column.addView(
            Button(this).apply {
                text = label
                setOnClickListener { onClick() }
            },
        )
        button("Share crash log") { CrashLog.share(this) }
        button("Open Veyra again") {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            finish()
        }
        column.addView(
            ScrollView(this).apply {
                addView(
                    TextView(this@CrashActivity).apply {
                        text = CrashLog.read(this@CrashActivity).orEmpty()
                        textSize = 11f
                        typeface = Typeface.MONOSPACE
                        setTextColor(Color.LTGRAY)
                        setTextIsSelectable(true)
                    },
                )
            },
        )
        setContentView(column)
    }
}
