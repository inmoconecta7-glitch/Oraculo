package com.oraculo.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * "Oye Oráculo": escucha en segundo plano, sin internet, solo su nombre.
 * Cuando lo oye, abre Oráculo listo para recibir la orden.
 */
class OyeOraculo : Service(), RecognitionListener {

    companion object {
        const val CANAL = "oye_oraculo"
        const val PAUSAR = "com.oraculo.app.PAUSAR"
        const val REANUDAR = "com.oraculo.app.REANUDAR"
        private const val MODELO_URL = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip"
        @Volatile var activo = false

        fun carpetaModelo(ctx: Context) = File(ctx.filesDir, "modelo-es")
        fun modeloListo(ctx: Context) = File(carpetaModelo(ctx), "conf/model.conf").exists()

        fun iniciar(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, OyeOraculo::class.java))
        }

        fun detener(ctx: Context) {
            ctx.stopService(Intent(ctx, OyeOraculo::class.java))
        }

        fun enviar(ctx: Context, accion: String) {
            if (activo) ctx.startService(Intent(ctx, OyeOraculo::class.java).setAction(accion))
        }

        /** Descarga el modelo de voz en español (unos 40 MB). Llamar en un hilo aparte. */
        fun descargarModelo(ctx: Context, progreso: (Int) -> Unit): Boolean = try {
            val destino = carpetaModelo(ctx)
            val temporal = File(ctx.filesDir, "modelo-tmp")
            temporal.deleteRecursively()
            temporal.mkdirs()
            val conexion = URL(MODELO_URL).openConnection()
            val total = conexion.contentLengthLong.coerceAtLeast(1)
            var leidos = 0L
            var ultimo = -1
            ZipInputStream(conexion.getInputStream().buffered()).use { zip ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val entrada = zip.nextEntry ?: break
                    val ruta = entrada.name.substringAfter('/', "")
                    if (ruta.isEmpty() || ruta.contains("..")) continue
                    val f = File(temporal, ruta)
                    if (entrada.isDirectory) { f.mkdirs(); continue }
                    f.parentFile?.mkdirs()
                    f.outputStream().use { out ->
                        while (true) {
                            val n = zip.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            leidos += n
                        }
                    }
                    val p = (leidos * 100 / (total * 1.6)).toInt().coerceAtMost(99)
                    if (p != ultimo) { ultimo = p; progreso(p) }
                }
            }
            destino.deleteRecursively()
            temporal.renameTo(destino)
            progreso(100)
            modeloListo(ctx)
        } catch (e: Exception) { false }
    }

    private var modelo: Model? = null
    private var servicio: SpeechService? = null
    private val principal = Handler(Looper.getMainLooper())
    private val reanudarLuego = Runnable { escuchar() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Oye Oráculo", NotificationManager.IMPORTANCE_LOW))
        val abrir = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notif = Notification.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("Oráculo te escucha")
            .setContentText("Di \"Oye Oráculo\" con la pantalla encendida")
            .setContentIntent(abrir)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 30) startForeground(7, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(7, notif)
        activo = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PAUSAR -> { pausar(); principal.removeCallbacks(reanudarLuego); principal.postDelayed(reanudarLuego, 30000) }
            REANUDAR -> { principal.removeCallbacks(reanudarLuego); principal.postDelayed(reanudarLuego, 800) }
            else -> escuchar()
        }
        return START_STICKY
    }

    private fun escuchar() {
        if (servicio != null) return
        if (!modeloListo(this)) { stopSelf(); return }
        Thread {
            try {
                val m = modelo ?: Model(carpetaModelo(this).absolutePath).also { modelo = it }
                val gramatica = "[\"oye oraculo\", \"oraculo\", \"hola oraculo\", \"[unk]\"]"
                val r = Recognizer(m, 16000f, gramatica)
                val s = SpeechService(r, 16000f)
                s.startListening(this)
                servicio = s
            } catch (e: Exception) {
                principal.post { stopSelf() }
            }
        }.start()
    }

    private fun pausar() {
        try { servicio?.stop(); servicio?.shutdown() } catch (_: Exception) {}
        servicio = null
    }

    private fun oido(texto: String?) {
        if (texto.isNullOrBlank()) return
        val frase = try { JSONObject(texto).optString("text", "") } catch (e: Exception) { "" }
        if (!frase.contains("oraculo")) return
        pausar()
        principal.removeCallbacks(reanudarLuego)
        principal.postDelayed(reanudarLuego, 30000)
        val i = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .putExtra(MainActivity.EXTRA_ESCUCHAR, true)
        if (Settings.canDrawOverlays(this)) {
            try { startActivity(i) } catch (_: Exception) {}
        } else {
            val pi = PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = Notification.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_notificacion)
                .setContentTitle("¿Me llamaste?")
                .setContentText("Toca para hablar con Oráculo")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java).notify(8, n)
        }
    }

    override fun onResult(hypothesis: String?) = oido(hypothesis)
    override fun onFinalResult(hypothesis: String?) = oido(hypothesis)
    override fun onPartialResult(hypothesis: String?) {}
    override fun onError(exception: Exception?) { pausar(); principal.postDelayed(reanudarLuego, 5000) }
    override fun onTimeout() { pausar(); principal.postDelayed(reanudarLuego, 500) }

    override fun onDestroy() {
        activo = false
        principal.removeCallbacksAndMessages(null)
        pausar()
        try { modelo?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
