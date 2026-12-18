package com.oraculo.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Cerebro de Oráculo: conversa con Gemini por internet.
 * Si la IA decide que hay que hacer algo en el celular, responde con líneas
 * "ACCION: <orden>" que el Motor ejecuta como si las hubieras dicho tú.
 */
class Cerebro(private val a: MainActivity) {

    data class Respuesta(val texto: String, val acciones: List<String>)

    private val historial = mutableListOf<Pair<String, String>>() // (rol, texto)
    private val base = "https://generativelanguage.googleapis.com/v1beta"

    val clave: String get() = a.prefs.getString("gemini_clave", "").orEmpty().trim()
    fun tieneClave() = clave.isNotEmpty()

    private var modelo: String
        get() = a.prefs.getString("gemini_modelo", "gemini-flash-latest") ?: "gemini-flash-latest"
        set(v) { a.prefs.edit().putString("gemini_modelo", v).apply() }

    fun olvidar() = historial.clear()

    private fun instrucciones(): String {
        val nombre = a.prefs.getString("nombre_usuario", "").orEmpty()
        val estilo = when (a.prefs.getString("personalidad", "misteriosa")) {
            "amistosa" -> "Hablas de forma cálida, cercana y alegre."
            "formal" -> "Hablas de forma formal, precisa y respetuosa."
            "divertida" -> "Hablas con humor ligero e ingenio, sin dejar de ser útil."
            else -> "Hablas con un tono sereno, sabio y algo misterioso, como un oráculo antiguo, pero siempre claro y útil."
        }
        val hoy = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy, HH:mm", Locale("es")).format(Date())
        return """
Eres Oráculo, una asistente de voz femenina que vive en el celular Android de ${if (nombre.isNotBlank()) nombre else "tu usuario"}. Tu emblema es un cuervo dorado de tres patas, símbolo de pensamiento y memoria.
$estilo
Respondes siempre en español. Tus respuestas se leen en voz alta: sé breve (máximo 3 o 4 frases salvo que te pidan más detalle), sin markdown, sin listas con símbolos, sin emojis ni enlaces.
Fecha y hora actual: $hoy.
Puedes buscar información actual en internet cuando haga falta.

Además puedes controlar el celular. Si el usuario quiere que hagas algo en el teléfono, añade al final de tu respuesta una o más líneas que empiecen con "ACCION:" seguidas de una orden simple, una por línea. Órdenes que entiendes:
- brillo al 40 / sube el brillo / baja el brillo / brillo automático
- volumen al 70 / sube el volumen / baja el volumen del timbre / modo silencio / modo vibración / activa no molestar / desactiva no molestar
- enciende la linterna / apaga la linterna
- manda a NOMBRE: MENSAJE   (WhatsApp)
- llama a NOMBRE
- abre NOMBRE_DE_APP
- comparte mi última foto en instagram / edita mi último video en capcut / manda mi última foto a canva
- pon una alarma a las 7:30 / temporizador de 10 minutos
- crea un evento llamado TITULO mañana a las 9
- anota TEXTO / lee mis notas
- cambia el fondo por una foto al azar
- ordena mis fotos por mes / ordena mis descargas / busca archivos repetidos
- activa la rotación / bloquea la rotación
- conecta mis audífonos / cambia la salida de audio / transmite la pantalla / qué dispositivos están conectados
- busca TEXTO en youtube
Ejemplo: si te dicen "estoy en el cine", puedes responder "Pongo tu celular en silencio y bajo el brillo. Disfruta la película." y luego las líneas "ACCION: modo silencio" y "ACCION: brillo al 10".
Nunca inventes que hiciste algo sin incluir su ACCION.
""".trimIndent()
    }

    /** Llamada bloqueante: úsala en un hilo aparte. */
    fun preguntar(texto: String): Respuesta {
        if (!tieneClave()) return Respuesta(
            "Para responder preguntas necesito conectarme a Gemini. Ve a Permisos y pega tu clave de Gemini.", emptyList())
        historial.add("user" to texto)
        while (historial.size > 16) historial.removeAt(0)

        var r = intentar(conBusqueda = true)
        if (r == null) r = intentar(conBusqueda = false)
        if (r == null && buscarModelo()) r = intentar(conBusqueda = false)
        if (r == null) {
            historial.removeAt(historial.size - 1)
            return Respuesta(ultimoError ?: "No pude conectarme con Gemini. Revisa tu internet o tu clave.", emptyList())
        }
        historial.add("model" to r)
        val acciones = r.lines().filter { it.trim().startsWith("ACCION:", true) }
            .map { it.trim().substringAfter(":").trim() }.filter { it.isNotEmpty() }
        val limpio = r.lines().filterNot { it.trim().startsWith("ACCION:", true) }.joinToString(" ")
            .replace(Regex("[*#_`>]+"), "").replace(Regex("\\[(.*?)]\\(.*?\\)"), "$1")
            .replace(Regex("\\s+"), " ").trim()
        return Respuesta(limpio, acciones)
    }

    private var ultimoError: String? = null

    private fun intentar(conBusqueda: Boolean): String? {
        val cuerpo = JSONObject()
        cuerpo.put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instrucciones()))))
        val contenidos = JSONArray()
        for ((rol, t) in historial) {
            contenidos.put(JSONObject().put("role", rol).put("parts", JSONArray().put(JSONObject().put("text", t))))
        }
        cuerpo.put("contents", contenidos)
        if (conBusqueda) cuerpo.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        cuerpo.put("generationConfig", JSONObject().put("temperature", 0.8).put("maxOutputTokens", 800))

        return try {
            val (codigo, texto) = post("$base/models/$modelo:generateContent", cuerpo.toString())
            if (codigo !in 200..299) {
                ultimoError = when (codigo) {
                    400, 401, 403 -> if (texto.contains("API key", true) || texto.contains("API_KEY", true))
                        "Tu clave de Gemini no es válida. Revísala en Permisos." else null
                    429 -> "Llegaste al límite gratuito de Gemini por ahora. Intenta en un rato."
                    else -> null
                }
                return null
            }
            val json = JSONObject(texto)
            val partes = json.getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts")
            val sb = StringBuilder()
            for (i in 0 until partes.length()) {
                val p = partes.getJSONObject(i)
                if (p.optBoolean("thought", false)) continue
                sb.append(p.optString("text"))
            }
            sb.toString().trim().ifEmpty { null }
        } catch (e: Exception) {
            ultimoError = "No pude conectarme a internet."
            null
        }
    }

    /** Si el modelo guardado ya no existe, elige el modelo Flash más reciente disponible. */
    private fun buscarModelo(): Boolean = try {
        val (codigo, texto) = get("$base/models?pageSize=200")
        if (codigo !in 200..299) false else {
            val lista = JSONObject(texto).getJSONArray("models")
            val nombres = (0 until lista.length()).map { lista.getJSONObject(it) }
                .filter { m ->
                    val metodos = m.optJSONArray("supportedGenerationMethods")
                    metodos != null && (0 until metodos.length()).any { metodos.getString(it) == "generateContent" }
                }
                .map { it.getString("name").removePrefix("models/") }
                .filter { it.contains("flash") && !it.contains("image") && !it.contains("tts") && !it.contains("live") }
            val elegido = nombres.firstOrNull { it.contains("latest") } ?: nombres.sortedDescending().firstOrNull()
            if (elegido != null && elegido != modelo) { modelo = elegido; true } else false
        }
    } catch (e: Exception) { false }

    private fun post(url: String, cuerpo: String): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 60000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.setRequestProperty("x-goog-api-key", clave)
        c.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }
        return leer(c)
    }

    private fun get(url: String): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("x-goog-api-key", clave)
        return leer(c)
    }

    private fun leer(c: HttpURLConnection): Pair<Int, String> {
        val codigo = c.responseCode
        val flujo = if (codigo in 200..299) c.inputStream else c.errorStream
        val texto = flujo?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        c.disconnect()
        return codigo to texto
    }

    /** Comprueba la clave con una pregunta mínima. */
    fun probarClave(): String {
        val r = preguntar("Responde solo: conectada.")
        olvidar()
        return if (r.texto.contains("conectad", true)) "Listo, ya estoy conectada a Gemini." else r.texto
    }
}
