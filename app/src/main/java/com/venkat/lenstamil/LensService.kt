package com.venkat.lenstamil

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs

class LensService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var frame: View
    private lateinit var resultView: TextView
    private lateinit var frameParams: WindowManager.LayoutParams
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundWithNotification()

        val resultCode = intent?.getIntExtra("resultCode", 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data")
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        projection?.registerCallback(object : MediaProjection.Callback() {}, handler)

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        showFrame()
        showResult()
        Toast.makeText(this, "Frame-அ இழுத்து வச்சு தட்டுங்க 🔍 Long press = close", Toast.LENGTH_LONG).show()
        return START_NOT_STICKY
    }

    private fun startForegroundWithNotification() {
        val channelId = "lens"
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(channelId, "Lens Tamil", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, channelId)
                .setContentTitle("Lens Tamil 🔍")
                .setContentText("Lens frame மிதக்குது")
                .setSmallIcon(android.R.drawable.ic_menu_search)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Lens Tamil 🔍")
                .setContentText("Lens frame மிதக்குது")
                .setSmallIcon(android.R.drawable.ic_menu_search)
                .build()
        }
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notification)
        }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun showFrame() {
        frame = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.argb(30, 0, 200, 0))
                setStroke(6, Color.GREEN)
                cornerRadius = 24f
            }
        }
        frameParams = WindowManager.LayoutParams(
            750, 320,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 80
            y = 300
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var downTime = 0L

        frame.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = frameParams.x
                    startY = frameParams.y
                    downTime = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    frameParams.x = startX + (event.rawX - downX).toInt()
                    frameParams.y = startY + (event.rawY - downY).toInt()
                    windowManager.updateViewLayout(frame, frameParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - downX) + abs(event.rawY - downY)
                    val time = System.currentTimeMillis() - downTime
                    if (time > 800 && moved < 30) {
                        Toast.makeText(this, "Lens close 👋", Toast.LENGTH_SHORT).show()
                        stopSelf()
                    } else if (moved < 30) {
                        captureAndTranslate()
                    }
                    true
                }
                else -> false
            }
        }
        windowManager.addView(frame, frameParams)
    }

    private fun showResult() {
        resultView = TextView(this).apply {
            text = "Frame-க்குள்ள English வச்சு frame-அ தட்டுங்க"
            textSize = 17f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(220, 0, 0, 0))
            setPadding(32, 24, 32, 24)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
        }
        windowManager.addView(resultView, params)
    }

    private fun captureAndTranslate() {
        resultView.text = "படிக்கிறேன்... 👀"
        val location = IntArray(2)
        frame.getLocationOnScreen(location)
        val cropX = location[0]
        val cropY = location[1]
        val cropW = frame.width
        val cropH = frame.height

        frame.visibility = View.INVISIBLE
        resultView.visibility = View.INVISIBLE

        handler.postDelayed({
            try {
                captureScreen { bitmap ->
                    frame.visibility = View.VISIBLE
                    resultView.visibility = View.VISIBLE
                    if (bitmap == null) {
                        resultView.text = "Screen படிக்க முடியல ❌"
                        return@captureScreen
                    }
                    val x = cropX.coerceIn(0, bitmap.width - 1)
                    val y = cropY.coerceIn(0, bitmap.height - 1)
                    val w = cropW.coerceAtMost(bitmap.width - x)
                    val h = cropH.coerceAtMost(bitmap.height - y)
                    val cropped = Bitmap.createBitmap(bitmap, x, y, w, h)
                    readText(cropped)
                }
            } catch (e: Exception) {
                frame.visibility = View.VISIBLE
                resultView.visibility = View.VISIBLE
                resultView.text = "Error ❌ ${e.message}"
            }
        }, 350)
    }

    private fun captureScreen(callback: (Bitmap?) -> Unit) {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        imageReader?.close()
        virtualDisplay?.release()
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)

        var done = false
        imageReader?.setOnImageAvailableListener({ reader ->
            if (done) return@setOnImageAvailableListener
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            done = true
            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val bitmap = Bitmap.createBitmap(
                    width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888
                )
                bitmap.copyPixelsFromBuffer(buffer)
                val finalBitmap = Bitmap.createBitmap(bitmap, 0, 0, width, height)
                image.close()
                virtualDisplay?.release()
                callback(finalBitmap)
            } catch (e: Exception) {
                image.close()
                callback(null)
            }
        }, handler)

        virtualDisplay = projection?.createVirtualDisplay(
            "LensTamil", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, handler
        )
    }

    private fun readText(bitmap: Bitmap) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val english = visionText.text.trim()
                if (english.isEmpty()) {
                    resultView.text = "Text தெரியல சார் ❌ Frame-அ சரியா வைங்க"
                } else {
                    translate(english)
                }
            }
            .addOnFailureListener {
                resultView.text = "படிக்க முடியல ❌ ${it.message}"
            }
    }

    private fun translate(english: String) {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
        val translator = Translation.getClient(options)
        translator.translate(english)
            .addOnSuccessListener { tamil ->
                resultView.text = "$english\n\n➡️ $tamil"
            }
            .addOnFailureListener {
                resultView.text = "$english\n\nTranslate fail ❌ Model download ஆகல போல"
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { windowManager.removeView(frame) } catch (e: Exception) {}
        try { windowManager.removeView(resultView) } catch (e: Exception) {}
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
    }
}
