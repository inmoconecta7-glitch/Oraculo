package com.oraculo.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.PresetReverb
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.io.File
import java.util.Locale

/**
 * Voz de Oráculo: femenina, grave, pausada y con eco de sala grande.
 * Usa el motor de voz del celular (Google, Samsung…).
 */
class Voz(private val ctx: Context) : TextToSpeech.OnInitListener {

    private val tts = TextToSpeech(ctx, this)
    private val prefs = ctx.getSharedPreferences("oraculo", Context.MODE_PRIVATE)
    private val principal = Handler(Looper.getMainLooper())
    private var listo = false
    private var reproductor: MediaPlayer? = null
    private var eco: PresetReverb? = null
    private var pendiente: String? = null
    private var vocesEs: List<Voice> = emptyList()

    var conEco: Boolean
        get() = prefs.getBoolean("eco", true)
        set(v) { prefs.edit().putBoolean("eco", v).apply() }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val opciones = listOf(Locale.getDefault(), Locale("es", "US"), Locale("es", "ES"), Locale("es"))
        for (l in opciones) {
            if (l.language != "es") continue
            val r = tts.setLanguage(l)
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) break
        }
        vocesEs = try {
            tts.voices.orEmpty()
                .filter { it.locale.language == "es" && !it.isNetworkConnectionRequired }
                .sortedBy { it.name }
        } catch (e: Exception) { emptyList() }
        aplicarVoz()
        tts.setPitch(0.80f)       // más grave
        tts.setSpeechRate(0.85f)  // más lenta y solemne
        listo = true
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id != null && id.startsWith("archivo")) principal.post { reproducirConEco() }
            }
            @Deprecated("Requerido por la API")
            override fun onError(id: String?) {
                val t = ultimoTexto
                if (id != null && id.startsWith("archivo") && t != null) {
                    principal.post { tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "directo") }
                }
            }
        })
        pendiente?.let { hablar(it); pendiente = null }
    }

    private fun aplicarVoz() {
        val guardada = prefs.getString("voz", null)
        val elegida = vocesEs.firstOrNull { it.name == guardada }
            ?: vocesEs.firstOrNull { v ->
                v.name.contains("female", true) || v.features.orEmpty().any { it.contains("female", true) }
            }
        if (elegida != null) tts.voice = elegida
    }

    /** Pasa a la siguiente voz en español instalada y devuelve su nombre. */
    fun siguienteVoz(): String {
        if (vocesEs.isEmpty()) return "No encontré otras voces en español en este celular."
        val actual = vocesEs.indexOfFirst { it.name == tts.voice?.name }
        val nueva = vocesEs[(actual + 1).mod(vocesEs.size)]
        prefs.edit().putString("voz", nueva.name).apply()
        tts.voice = nueva
        return "Voz ${(vocesEs.indexOf(nueva) + 1)} de ${vocesEs.size}"
    }

    private var ultimoTexto: String? = null
    private val archivo: File get() = File(ctx.cacheDir, "voz_oraculo.wav")

    fun hablar(texto: String) {
        if (texto.isBlank()) return
        if (!listo) { pendiente = texto; return }
        detener()
        ultimoTexto = texto
        if (!conEco) {
            tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "directo")
            return
        }
        val r = tts.synthesizeToFile(texto, Bundle(), archivo, "archivo" + System.currentTimeMillis())
        if (r != TextToSpeech.SUCCESS) tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "directo")
    }

    private fun reproducirConEco() {
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(archivo.absolutePath)
            mp.prepare()
            try {
                val rv = PresetReverb(0, 0)
                rv.preset = PresetReverb.PRESET_LARGEHALL
                rv.enabled = true
                mp.attachAuxEffect(rv.id)
                mp.setAuxEffectSendLevel(0.55f)
                eco = rv
            } catch (e: Exception) {
                // Algunos celulares no permiten el eco: se escucha sin él.
            }
            mp.setOnCompletionListener { liberar() }
            mp.start()
            reproductor = mp
        } catch (e: Exception) {
            liberar()
            ultimoTexto?.let { tts.speak(it, TextToSpeech.QUEUE_FLUSH, null, "directo") }
        }
    }

    fun detener() {
        try { tts.stop() } catch (_: Exception) {}
        liberar()
    }

    private fun liberar() {
        try { reproductor?.release() } catch (_: Exception) {}
        try { eco?.release() } catch (_: Exception) {}
        reproductor = null
        eco = null
    }

    fun cerrar() {
        detener()
        tts.shutdown()
    }
}
