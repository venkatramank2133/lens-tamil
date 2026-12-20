package com.venkat.lenstamil

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

class MainActivity : Activity() {

    private lateinit var status: TextView
    private val REQUEST_CAPTURE = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this)
        layout.orientation = LinearLayout.VERTICAL
        layout.gravity = Gravity.CENTER
        layout.setPadding(48, 48, 48, 48)
        layout.setBackgroundColor(Color.WHITE)

        val title = TextView(this)
        title.text = "🔍 Lens Tamil"
        title.textSize = 32f
        title.setTextColor(Color.BLACK)
        title.gravity = Gravity.CENTER

        status = TextView(this)
        status.text = "Tamil model download ஆகுது... ⏳"
        status.textSize = 18f
        status.setTextColor(Color.DKGRAY)
        status.gravity = Gravity.CENTER
        status.setPadding(0, 40, 0, 40)

        val button = Button(this)
        button.text = "LENS START பண்ணு 🔍"
        button.textSize = 20f
        button.setPadding(32, 32, 32, 32)
        button.setOnClickListener { startLens() }

        val help = TextView(this)
        help.text = "பச்சை frame மிதக்கும் 🟩\nFrame-அ இழுத்து English மேல வச்சு தட்டுங்க\nLong press பண்ணா close ஆகும்"
        help.textSize = 16f
        help.setTextColor(Color.GRAY)
        help.gravity = Gravity.CENTER
        help.setPadding(0, 40, 0, 0)

        layout.addView(title)
        layout.addView(status)
        layout.addView(button)
        layout.addView(help)
        setContentView(layout)

        downloadTamilModel()
    }

    private fun downloadTamilModel() {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
        val translator = Translation.getClient(options)
        val conditions = DownloadConditions.Builder().build()
        translator.downloadModelIfNeeded(conditions)
            .addOnSuccessListener {
                status.text = "Ready ✅ Tamil model வந்துடுச்சு"
            }
            .addOnFailureListener {
                status.text = "Model download fail ❌ Internet check பண்ணுங்க"
            }
    }

    private fun startLens() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow display over other apps on பண்ணுங்க சார்", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CAPTURE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                val intent = Intent(this@MainActivity, LensService::class.java)
                intent.putExtra("resultCode", resultCode)
                intent.putExtra("data", data)
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }
                Toast.makeText(this, "Lens start ஆயிடுச்சு 🟩", Toast.LENGTH_SHORT).show()
                moveTaskToBack(true)
            } else {
                Toast.makeText(this, "Screen capture allow பண்ணல ❌", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
