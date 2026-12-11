package com.jarvis.aviatoranalytics

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import java.util.concurrent.atomic.AtomicBoolean
import java.util.Locale

class OverlayCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var thread: HandlerThread? = null
    private var overlay: TextView? = null
    private var windowManager: WindowManager? = null
    private val processing = AtomicBoolean(false)
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private var lastSequenceSignature = ""
    private var textToSpeech: TextToSpeech? = null
    @Volatile private var speechReady = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        createNotificationChannel()
        val stopIntent = Intent(this, OverlayCaptureService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this, 4202, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("JARVIS Scanner ativo")
            .setContentText("Leitura automática da tela em andamento.")
            .addAction(android.R.drawable.ic_media_pause, "Parar", stopPendingIntent)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (projection == null) {
            val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
            val data = if (Build.VERSION.SDK_INT >= 33) {
                intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(EXTRA_RESULT_DATA)
            }
            if (resultCode == 0 || data == null) {
                stopSelf()
                return START_NOT_STICKY
            }
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            startCapture()
        }
        return START_NOT_STICKY
    }

    private fun startCapture() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        thread = HandlerThread("JarvisScreenReader").also { it.start() }
        textToSpeech = TextToSpeech(applicationContext) { status ->
            speechReady = status == TextToSpeech.SUCCESS
            if (speechReady) {
                textToSpeech?.language = Locale("pt", "BR")
                textToSpeech?.setSpeechRate(1.0f)
            }
        }
        showOverlay()
        val metrics = resources.displayMetrics
        reader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, Handler(thread!!.looper))
        display = projection?.createVirtualDisplay(
            "JarvisAviatorCapture",
            metrics.widthPixels,
            metrics.heightPixels,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface,
            null,
            Handler(thread!!.looper)
        )
        reader?.setOnImageAvailableListener({ source ->
            val image = try { source.acquireLatestImage() } catch (_: Exception) { null }
            if (image != null) {
                if (processing.compareAndSet(false, true)) {
                    try {
                        val plane = image.planes[0]
                        val buffer = plane.buffer
                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride
                        val rowPadding = rowStride - pixelStride * image.width
                        val bitmap = Bitmap.createBitmap(
                            image.width + rowPadding / pixelStride,
                            image.height,
                            Bitmap.Config.ARGB_8888
                        )
                        bitmap.copyPixelsFromBuffer(buffer)
                        val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
                        bitmap.recycle()
                        recognize(cropped)
                    } catch (_: Exception) {
                        processing.set(false)
                    }
                }
                image.close()
            }
        }, Handler(thread!!.looper))
    }

    private fun recognize(bitmap: Bitmap) {
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                val values = Regex("""(?i)(?<![\d.])(\d{1,5}[.,]\d{1,2})\s*x""")
                    .findAll(result.text)
                    .map { it.groupValues[1].replace(',', '.') }
                    .toList()
                if (values.isNotEmpty()) {
                    // Compare the visible sequence so equal consecutive multipliers can be detected.
                    val sequence = values.takeLast(8)
                    val signature = sequence.joinToString("|")
                    if (signature != lastSequenceSignature) {
                        lastSequenceSignature = signature
                        val value = sequence.last()
                        val number = value.toDoubleOrNull()
                        val prefs = getSharedPreferences("jarvis_data", MODE_PRIVATE)
                        val rounds = JSONArray(prefs.getString("rounds", "[]"))
                        if (number != null && number >= 1.0 && number <= 1000000.0) {
                            rounds.put(number)
                            while (rounds.length() > 2000) rounds.remove(0)
                            prefs.edit().putString("rounds", rounds.toString()).apply()
                            val recent = (0 until rounds.length()).mapNotNull { i ->
                                rounds.optDouble(i).takeIf { n -> n.isFinite() }
                            }.takeLast(100)
                            val total = recent.size.coerceAtLeast(1)
                            val under2 = recent.count { it < 2.0 } * 100 / total
                            val mid = recent.count { it >= 2.0 && it < 10.0 } * 100 / total
                            val over10 = recent.count { it >= 10.0 } * 100 / total
                            val dominant = maxOf(under2, mid, over10)
                            val band = when (dominant) {
                                under2 -> "<2x"
                                mid -> "2–9,99x"
                                else -> "10x+"
                            }
                            val last20 = recent.takeLast(20)
                            val hitRate2x = if (last20.isEmpty()) 0 else
                                last20.count { it >= 2.0 } * 100 / last20.size
                            val lastThree = recent.takeLast(3)
                            val threeLowInRow = lastThree.size == 3 && lastThree.all { it < 2.0 }
                            val decision = when {
                                recent.size < 30 -> "NÃO ENTRAR"
                                threeLowInRow -> "NÃO ENTRAR"
                                last20.size == 20 && hitRate2x >= 70 -> "ENTRAR"
                                else -> "NÃO ENTRAR"
                            }
                            val reason = when {
                                recent.size < 30 -> "amostra insuficiente: preciso de 30 rodadas"
                                threeLowInRow -> "três resultados recentes abaixo de 2x"
                                last20.size == 20 && hitRate2x >= 70 -> "14 ou mais das últimas 20 rodadas ficaram em 2x ou mais"
                                else -> "histórico recente não atingiu o critério estatístico definido"
                            }
                            val tip = "$decision — $reason. Isso não prevê a próxima rodada."
                            updateOverlay("JARVIS • rodada lida: $value×\\nSINAL: $decision\\nMOTIVO: $reason\\nFrequência histórica 2x+ nas últimas 20: $hitRate2x%\\nAnálise estatística, não garantia")
                            announce("JARVIS. Rodada lida: $value vezes. Sinal: $decision. Motivo: $reason. Atenção: isso não prevê nem garante o próximo resultado.")
                        }
                    }
                }
            }
            .addOnFailureListener { updateOverlay("JARVIS • lendo a tela…") }
            .addOnCompleteListener {
                bitmap.recycle()
                processing.set(false)
            }
    }

    private fun announce(message: String) {
        if (speechReady) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis_round_announcement")
            } else {
                @Suppress("DEPRECATION")
                textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null)
            }
        }
    }

    private fun showOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlay = TextView(this).apply {
            text = "JARVIS • scanner ativo"
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(0xDD172235.toInt())
            setPadding(22, 16, 22, 16)
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 18; y = 160 }
        try { windowManager?.addView(overlay, params) } catch (_: Exception) { }
    }

    private fun updateOverlay(text: String) {
        overlay?.post { overlay?.text = text }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS Scanner", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        try { display?.release() } catch (_: Exception) { }
        try { reader?.close() } catch (_: Exception) { }
        try { projection?.stop() } catch (_: Exception) { }
        try { overlay?.let { windowManager?.removeView(it) } } catch (_: Exception) { }
        try { textToSpeech?.stop(); textToSpeech?.shutdown() } catch (_: Exception) { }
        textToSpeech = null
        speechReady = false
        thread?.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.jarvis.aviatoranalytics.STOP_SCANNER"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL_ID = "jarvis_scanner"
        private const val NOTIFICATION_ID = 4201
    }
}
