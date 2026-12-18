package com.oraculo.app

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.provider.Settings

/** Audífonos, parlantes y otros dispositivos. */
class Dispositivos(private val a: MainActivity) {

    private val audio = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun tienePermisoBt() =
        a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Qué está sonando por dónde y qué aparatos Bluetooth conoce el celular. */
    fun estado(): String {
        val salidas = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE && it.type != AudioDeviceInfo.TYPE_TELEPHONY }
            .mapNotNull { d ->
                when (d.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER ->
                        d.productName?.toString()?.ifBlank { null } ?: "un aparato Bluetooth"
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "audífonos con cable"
                    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "un aparato USB"
                    else -> null
                }
            }.distinct()
        val conectados = if (salidas.isEmpty()) "Ahora el sonido sale por el parlante del celular."
        else "Ahora tienes conectado: ${salidas.joinToString(", ")}."
        if (!tienePermisoBt()) return conectados
        val emparejados = try {
            val bt = (a.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            if (bt == null) "" else if (!bt.isEnabled) " El Bluetooth está apagado."
            else bt.bondedDevices.mapNotNull { it.name }.take(6).let {
                if (it.isEmpty()) "" else " Aparatos guardados: ${it.joinToString(", ")}."
            }
        } catch (e: SecurityException) { "" }
        return conectados + emparejados
    }

    fun pedirPermisoBt() = a.pedirPermisos(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))

    /** Abre la lista de Bluetooth para tocar los audífonos o el parlante. */
    fun conectar(): String {
        a.abrir(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        return "Te abrí el Bluetooth. Toca tus audífonos o tu parlante para conectarlos; Android no deja que una app lo haga sola."
    }

    /** Selector de salida de audio (celular, audífonos, parlante, TV). */
    fun cambiarSalida(): String {
        val i = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
            .setPackage("com.android.systemui")
            .putExtra("package_name", a.packageName)
        if (Build.VERSION.SDK_INT >= 30 && a.enviarDifusion(i)) return "Elige por dónde quieres escuchar."
        a.abrir(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        return "Te abrí el Bluetooth para elegir la salida de audio."
    }

    fun transmitir(): String {
        if (!a.abrir(Intent(Settings.ACTION_CAST_SETTINGS))) a.abrir(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        return "Elige la pantalla o TV donde quieres transmitir."
    }
}
