package com.oraculo.app

import android.app.NotificationManager
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.MediaStore
import android.provider.Settings
import kotlin.random.Random

/** Control del celular: brillo, volumen, silencio, linterna, fondo, rotación. */
class Sistema(private val a: MainActivity) {

    private val audio = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notif = a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private var linternaEncendida = false

    fun puedeEscribirAjustes() = Settings.System.canWrite(a)

    fun pedirPermisoAjustes() {
        a.abrir(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + a.packageName)))
    }

    fun tieneNoMolestar() = notif.isNotificationPolicyAccessGranted

    fun pedirNoMolestar() = a.abrir(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    private fun sinPermisoAjustes(): String {
        pedirPermisoAjustes()
        return "Necesito el permiso para modificar ajustes del sistema. Actívalo y vuelve a pedírmelo."
    }

    // ---------- Brillo ----------
    fun brilloActual(): Int = try {
        Settings.System.getInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 / 255
    } catch (e: Exception) { 50 }

    fun brillo(porcentaje: Int): String {
        if (!puedeEscribirAjustes()) return sinPermisoAjustes()
        val p = porcentaje.coerceIn(1, 100)
        Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, p * 255 / 100)
        return "Brillo al $p por ciento."
    }

    fun brilloAutomatico(): String {
        if (!puedeEscribirAjustes()) return sinPermisoAjustes()
        Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
        return "Brillo automático activado."
    }

    // ---------- Volumen ----------
    fun volumenActual(flujo: Int): Int {
        val max = audio.getStreamMaxVolume(flujo)
        return if (max == 0) 0 else audio.getStreamVolume(flujo) * 100 / max
    }

    fun volumen(flujo: Int, porcentaje: Int, nombre: String): String {
        val max = audio.getStreamMaxVolume(flujo)
        val p = porcentaje.coerceIn(0, 100)
        return try {
            audio.setStreamVolume(flujo, Math.round(max * p / 100f), AudioManager.FLAG_SHOW_UI)
            "Volumen $nombre al $p por ciento."
        } catch (e: SecurityException) {
            pedirNoMolestar()
            "Para cambiar ese volumen necesito acceso a No molestar. Actívalo y vuelve a pedírmelo."
        }
    }

    fun modoTimbre(modo: Int): String {
        if (modo != AudioManager.RINGER_MODE_NORMAL && !tieneNoMolestar()) {
            pedirNoMolestar()
            return "Necesito acceso a No molestar. Actívalo para Oráculo y vuelve a pedírmelo."
        }
        return try {
            audio.ringerMode = modo
            when (modo) {
                AudioManager.RINGER_MODE_SILENT -> "Modo silencio activado."
                AudioManager.RINGER_MODE_VIBRATE -> "Modo vibración activado."
                else -> "Sonido normal activado."
            }
        } catch (e: SecurityException) {
            pedirNoMolestar()
            "Necesito acceso a No molestar para hacerlo."
        }
    }

    fun noMolestar(activar: Boolean): String {
        if (!tieneNoMolestar()) {
            pedirNoMolestar()
            return "Necesito acceso a No molestar. Actívalo para Oráculo y vuelve a pedírmelo."
        }
        notif.setInterruptionFilter(
            if (activar) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return if (activar) "No molestar activado." else "No molestar desactivado."
    }

    // ---------- Linterna ----------
    fun linterna(encender: Boolean): String {
        val cm = a.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        return try {
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "Este celular no tiene linterna."
            cm.setTorchMode(id, encender)
            linternaEncendida = encender
            if (encender) "Linterna encendida." else "Linterna apagada."
        } catch (e: Exception) {
            "No pude usar la linterna. Quizás la cámara está en uso."
        }
    }

    fun alternarLinterna() = linterna(!linternaEncendida)

    // ---------- Rotación ----------
    fun rotacion(activar: Boolean): String {
        if (!puedeEscribirAjustes()) return sinPermisoAjustes()
        Settings.System.putInt(a.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (activar) 1 else 0)
        return if (activar) "Rotación automática activada." else "Rotación bloqueada."
    }

    // ---------- Fondo de pantalla ----------
    /** destino: WallpaperManager.FLAG_SYSTEM, FLAG_LOCK o ambos. */
    fun ponerFondo(uri: Uri, destino: Int, alTerminar: (String) -> Unit) {
        Thread {
            val r = try {
                a.contentResolver.openInputStream(uri).use { entrada ->
                    WallpaperManager.getInstance(a).setStream(entrada, null, true, destino)
                }
                "Listo, cambié el fondo de pantalla."
            } catch (e: Exception) {
                "No pude cambiar el fondo con esa imagen."
            }
            alTerminar(r)
        }.start()
    }

    fun fotoAlAzar(): Uri? = consultarFoto(aleatoria = true)
    fun ultimaFoto(): Uri? = consultarFoto(aleatoria = false)

    private fun consultarFoto(aleatoria: Boolean): Uri? {
        val col = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        a.contentResolver.query(col, arrayOf(MediaStore.Images.Media._ID), null, null,
            MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
            if (c.count == 0) return null
            val pos = if (aleatoria) Random.nextInt(c.count) else 0
            if (!c.moveToPosition(pos)) return null
            return Uri.withAppendedPath(col, c.getLong(0).toString())
        }
        return null
    }

    // ---------- Información ----------
    fun bateria(): String {
        val bm = a.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val nivel = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val cargando = bm.isCharging
        return "Tienes $nivel por ciento de batería" + if (cargando) ", y se está cargando." else "."
    }

    // ---------- Paneles que Android no deja cambiar directamente ----------
    fun panel(que: String): String {
        val (intent, nombre) = when (que) {
            "wifi" -> Intent(Settings.Panel.ACTION_WIFI) to "el Wi-Fi"
            "datos" -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to "los datos"
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "el Bluetooth"
            "ubicacion" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to "la ubicación"
            "avion" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS) to "el modo avión"
            "pantalla" -> Intent(Settings.ACTION_DISPLAY_SETTINGS) to "la pantalla"
            else -> Intent(Settings.ACTION_SETTINGS) to "la configuración"
        }
        a.abrir(intent)
        return "Android no deja que una app cambie $nombre sola. Te abrí el control, solo tócalo."
    }
}
