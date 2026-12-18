package com.oraculo.app

import java.text.Normalizer
import java.util.Calendar

/** Utilidades para entender frases en español. */
object Texto {

    /** Minúsculas, sin tildes ni signos (conserva ":" y "%"). */
    fun normalizar(s: String): String {
        val sinTildes = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return sinTildes
            .replace(Regex("[¿?¡!.,;\"“”«»]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private val palabras = mapOf(
        "cero" to 0, "un" to 1, "uno" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4,
        "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10,
        "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "quince" to 15,
        "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19,
        "veinte" to 20, "veintiun" to 21, "veintiuno" to 21, "veintiuna" to 21, "veintidos" to 22,
        "veintitres" to 23, "veinticuatro" to 24, "veinticinco" to 25, "veintiseis" to 26,
        "veintisiete" to 27, "veintiocho" to 28, "veintinueve" to 29, "treinta" to 30,
        "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "setenta" to 70, "ochenta" to 80,
        "noventa" to 90, "cien" to 100, "ciento" to 100
    )

    /** Primer número de la frase, en cifras o en palabras ("treinta y cinco"). */
    fun primerNumero(t: String): Int? {
        Regex("\\d+").find(t)?.let { return it.value.toIntOrNull() }
        val tokens = t.split(" ")
        for (i in tokens.indices) {
            val v = palabras[tokens[i]] ?: continue
            if (v >= 30 && v % 10 == 0 && i + 2 < tokens.size && tokens[i + 1] == "y") {
                val u = palabras[tokens[i + 2]]
                if (u != null && u in 1..9) return v + u
            }
            return v
        }
        return null
    }

    /** Hora y minuto de frases como "a las 7", "a las 7:30", "a las 8 y media de la noche". */
    fun hora(t: String): Pair<Int, Int>? {
        if (t.contains("mediodia")) return 12 to 0
        if (t.contains("medianoche")) return 0 to 0
        val m = Regex("(?:a las|a la|para las|las)\\s+(\\d{1,2})(?::(\\d{2}))?").find(t)
        var h: Int
        var min = 0
        var resto: String
        if (m != null) {
            h = m.groupValues[1].toInt()
            if (m.groupValues[2].isNotEmpty()) min = m.groupValues[2].toInt()
            resto = t.substring(m.range.last + 1)
        } else {
            val m2 = Regex("(?:a las|a la|para las|las)\\s+([a-z]+)").find(t) ?: return null
            h = palabras[m2.groupValues[1]] ?: return null
            resto = t.substring(m2.range.last + 1)
        }
        if (min == 0) {
            when {
                resto.startsWith(" y media") -> min = 30
                resto.startsWith(" y cuarto") -> min = 15
                resto.startsWith(" menos cuarto") -> { min = 45; h -= 1 }
                else -> Regex("^ y (\\d{1,2})").find(resto)?.let { min = it.groupValues[1].toInt() }
            }
        }
        if ((t.contains("de la tarde") || t.contains("de la noche") || t.contains(" pm")) && h < 12) h += 12
        if (t.contains("de la manana") && h == 12) h = 0
        if (h < 0) h += 24
        if (h > 23 || min > 59) return null
        return h to min
    }

    /** Fecha y hora de inicio para un evento. Devuelve milisegundos. */
    fun momento(t: String): Long? {
        val hm = hora(t)
        val c = Calendar.getInstance()
        var diaIndicado = false
        when {
            t.contains("pasado manana") -> { c.add(Calendar.DAY_OF_YEAR, 2); diaIndicado = true }
            Regex("(^|\\s)manana(\\s|$)").containsMatchIn(t.replace("de la manana", "")) -> {
                c.add(Calendar.DAY_OF_YEAR, 1); diaIndicado = true
            }
            t.contains("hoy") -> diaIndicado = true
            else -> {
                val dias = listOf("domingo", "lunes", "martes", "miercoles", "jueves", "viernes", "sabado")
                val i = dias.indexOfFirst { t.contains(it) }
                if (i >= 0) {
                    val objetivo = i + 1 // Calendar.SUNDAY = 1
                    var dif = objetivo - c.get(Calendar.DAY_OF_WEEK)
                    if (dif <= 0) dif += 7
                    c.add(Calendar.DAY_OF_YEAR, dif)
                    diaIndicado = true
                }
            }
        }
        if (hm == null && !diaIndicado) return null
        c.set(Calendar.HOUR_OF_DAY, hm?.first ?: 9)
        c.set(Calendar.MINUTE, hm?.second ?: 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        if (!diaIndicado && c.timeInMillis < System.currentTimeMillis()) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    fun contiene(t: String, vararg claves: String) = claves.any { t.contains(it) }

    fun tamano(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format("%.1f GB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> String.format("%.0f MB", bytes / (1L shl 20).toDouble())
        else -> String.format("%.0f KB", bytes / 1024.0)
    }
}
