package com.oraculo.app

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Bloc de notas propio de Oráculo. */
class Notas(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("oraculo_notas", Context.MODE_PRIVATE)
    private val sep = "\u0001"

    fun todas(): List<String> =
        prefs.getString("lista", "").orEmpty().split(sep).filter { it.isNotBlank() }

    fun agregar(texto: String) {
        val fecha = SimpleDateFormat("d MMM, HH:mm", Locale("es")).format(Date())
        val nueva = todas() + "$fecha — ${texto.trim()}"
        prefs.edit().putString("lista", nueva.joinToString(sep)).apply()
    }

    fun borrarTodas() = prefs.edit().remove("lista").apply()
}
