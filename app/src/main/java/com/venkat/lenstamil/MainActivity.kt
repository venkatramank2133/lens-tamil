package com.venkat.lenstamil

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
    private val projectionCode = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Lens Tamil 🔍"
            textSize = 28f
        }

        status = TextView(this).apply {
            text = "Tamil model download ஆகுது..."
            textSize = 16f
            setPadding(0, 32, 0, 32)
        }

        val startButton = Button(this).apply {
            text = "LENS START பண்ணு"
            textSize = 18f
            setOnClickListener { startLens() }
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(startButton)
        setContentView(layout)

        downloadModel()
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2001)
        }
    }

    private fun downloadModel() {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
        val translator = Translation.getClient(options)
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener { status.text = "Ready ✅ Lens start பண்ணலாம்" }
            .addOnFailureListener { status.text = "Model download fail ❌ Internet check பண்ணுங்க" }
    }

    private fun startLens() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "முதல்ல மேல மிதக்க permission குடுங்க", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), projectionCode)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == projectionCode && resultCode == RESULT_OK && data != null) {
            val serviceIntent = Intent(this, LensService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("data", data)
            }
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            Toast.makeText(this, "Lens வந்துடும் 🔍", Toast.LENGTH_SHORT).show()
            moveTaskToBack(true)
        }
    }
}
