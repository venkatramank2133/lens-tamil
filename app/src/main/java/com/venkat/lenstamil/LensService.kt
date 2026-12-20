package com.venkat.lenstamil

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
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
    private lateinit var ball: TextView
    private lateinit var frameParams: WindowManager.LayoutParams
    private lateinit var ballParams: WindowManager.LayoutParams
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var latestBitmap: Bitmap? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var lastEnglish = ""
    private var busy = false
    private var frameShown = false
    private val handler = Handler(Looper.getMainLooper())

    private val loop = object : Runnable {
        override fun run() {
            if (frameShown) captureAndTranslate()
            handler.postDelayed(this, 1500)
        }
    }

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
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, handler)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        showFrame()
        showResult()
        showBall()
        setupCapture()
        handler.postDelayed(loop, 800)
        Toast.makeText(this, "🔍 பந்த தொட்டா frame வரும்", Toast.LENGTH_LONG).show()
        return START_NOT_STICKY
    }

    private fun setupCapture() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        val density = metrics.densityDpi
        imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        imageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * screenWidth
                val bitmap = Bitmap.createBitmap(
                    screenWidth + rowPadding / pixelStride,
                    screenHeight,
                    Bitmap.Config.ARGB_8888
                )
                bitmap.copyPixelsFromBuffer(buffer)
                latestBitmap = Bitmap.createBitmap(bitmap, 0, 0, screenWidth, screenHeight)
            } catch (e: Exception) {
            } finally {
                image.close()
            }
        }, handler)
        virtualDisplay = projection?.createVirtualDisplay(
            "LensTamil", screenWidth, screenHeight, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, handler
        )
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
                .setContentText("பந்து மிதக்குது")
                .setSmallIcon(android.R.drawable.ic_menu_search)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Lens Tamil 🔍")
                .setContentText("பந்து மிதக்குது")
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

    private fun showBall() {
        ball = TextView(this).apply {
            text = "🔍"
            textSize = 26f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(230, 22, 163, 74))
                setStroke(4, Color.WHITE)
            }
        }
        ballParams = WindowManager.LayoutParams(
            150, 150, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 400
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var downTime = 0L
        ball.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = ballParams.x; startY = ballParams.y
                    downTime = System.currentTimeMillis(); true
                }
                MotionEvent.ACTION_MOVE -> {
                    ballParams.x = startX + (event.rawX - downX).toInt()
                    ballParams.y = startY + (event.rawY - downY).toInt()
                    windowManager.updateViewLayout(ball, ballParams); true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - downX) + abs(event.rawY - downY)
                    val time = System.currentTimeMillis() - downTime
                    if (time > 800 && moved < 30) {
                        Toast.makeText(this, "Lens close 👋", Toast.LENGTH_SHORT).show()
                        stopSelf()
                    } else if (moved < 30) {
                        frameShown = !frameShown
                        frame.visibility = if (frameShown) View.VISIBLE else View.GONE
                        resultView.visibility = if (frameShown) View.VISIBLE else View.GONE
                        lastEnglish = ""
                        if (frameShown) {
                            resultView.text = "Frame-அ English மேல வைங்க 👀"
                        }
                    }
                    true
                }
                else -> false
            }
        }
        windowManager.addView(ball, ballParams)
    }

    private fun showFrame() {
        frame = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(6, Color.GREEN)
                cornerRadius = 26f
            }
            visibility = View.GONE
        }
        frameParams = WindowManager.LayoutParams(
            800, 640, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 80
            y = 600
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        frame.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = frameParams.x; startY = frameParams.y; true
                }
                MotionEvent.ACTION_MOVE -> {
                    frameParams.x = startX + (event.rawX - downX).toInt()
                    frameParams.y = startY + (event.rawY - downY).toInt()
                    windowManager.updateViewLayout(frame, frameParams); true
                }
                MotionEvent.ACTION_UP -> {
                    lastEnglish = ""; true
                }
                else -> false
            }
        }
        windowManager.addView(frame, frameParams)
    }

    private fun showResult() {
        resultView = TextView(this).apply {
            text = "Frame-அ English மேல வைங்க, தானா படிக்கும் 👀"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(220, 0, 0, 0))
            setPadding(32, 24, 32, 24)
            visibility = View.GONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM }
        windowManager.addView(resultView, params)
    }

    private fun captureAndTranslate() {
        if (busy) return
        val bitmap = latestBitmap ?: return
        val location = IntArray(2)
        frame.getLocationOnScreen(location)
        try {
            val inset = 14
            val x = (location[0] + inset).coerceIn(0, bitmap.width - 1)
            val y = (location[1] + inset).coerceIn(0, bitmap.height - 1)
            val w = (frame.width - inset * 2).coerceAtMost(bitmap.width - x)
            val h = (frame.height - inset * 2).coerceAtMost(bitmap.height - y)
            if (w <= 0 || h <= 0) return
            val cropped = Bitmap.createBitmap(bitmap, x, y, w, h)
            readText(cropped)
        } catch (e: Exception) {
        }
    }

    private fun readText(bitmap: Bitmap) {
        busy = true
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { visionText ->
                val english = visionText.text.trim()
                if (english.isEmpty()) {
                    if (lastEnglish.isNotEmpty()) {
                        lastEnglish = ""
                        resultView.text = "Frame-அ English மேல வைங்க 👀"
                    }
                    busy = false
                } else if (english == lastEnglish) {
                    busy = false
                } else {
                    lastEnglish = english
                    translate(english)
                }
            }
            .addOnFailureListener { busy = false }
    }

    private fun translate(english: String) {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.TAMIL)
            .build()
        Translation.getClient(options).translate(english)
            .addOnSuccessListener { tamil ->
                resultView.text = tamil
                busy = false
            }
            .addOnFailureListener {
                resultView.text = "மொழி மாத்த முடியல ❌"
                busy = false
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(loop)
        try { windowManager.removeView(frame) } catch (e: Exception) {}
        try { windowManager.removeView(resultView) } catch (e: Exception) {}
        try { windowManager.removeView(ball) } catch (e: Exception) {}
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
    }
}
