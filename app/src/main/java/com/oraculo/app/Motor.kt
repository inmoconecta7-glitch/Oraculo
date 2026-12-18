package com.oraculo.app

import android.accessibilityservice.AccessibilityService
import android.app.WallpaperManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Entiende lo que dices y decide qué hacer. Funciona sin internet y sin IA. */
class Motor(private val a: MainActivity) {

    private val sis = Sistema(a)
    private val apps = Apps(a)
    private val archivos = Archivos(a)
    private val notas = Notas(a)
    private val dispositivos = Dispositivos(a)
    val cerebro = Cerebro(a)
    private val principal = Handler(Looper.getMainLooper())

    private val verbos = "sube|baja|pon|ponme|abre|enciende|prende|apaga|manda|envia|envía|crea|cambia|activa|desactiva|ordena|organiza|llama|busca|toca|anota|apunta|comparte|silencia|quita"

    /** Ejecuta una o varias órdenes ("baja el brillo y luego abre WhatsApp"). */
    fun ejecutar(original: String) {
        val limpio = original.trim().replace(Regex("^(or[aá]culo)[,:]?\\s*", RegexOption.IGNORE_CASE), "")
        val partes = limpio
            .split(Regex("\\s+(?:y luego|luego|y despu[eé]s|despu[eé]s)\\s+|\\s+y\\s+(?=(?:$verbos)\\b)", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (partes.isEmpty()) return
        // Si una parte es un mensaje de WhatsApp, no la partimos más.
        val lista = if (esMensaje(limpio)) listOf(limpio) else partes
        lista.forEachIndexed { i, parte ->
            principal.postDelayed({
                val r = una(parte)
                if (r != null) a.responder(r)
            }, i * 1500L)
        }
    }

    private fun esMensaje(t: String) = REGEX_MENSAJE.containsMatchIn(t)

    /** Ejecuta una sola orden. Devuelve lo que Oráculo responde (o null si responde más tarde). */
    private fun una(original: String): String? {
        val t = Texto.normalizar(original)

        // ----- Ayuda -----
        if (t == "ayuda" || Texto.contiene(t, "que puedes hacer", "que sabes hacer", "lista de comandos")) {
            a.mostrarPagina(MainActivity.Pagina.APPS)
            return "Puedo controlar el brillo, el volumen y la linterna, mandar mensajes por WhatsApp, abrir tus apps, " +
                "crear alarmas y eventos, tomar notas, cambiar el fondo y ordenar tus fotos. Mira los ejemplos en pantalla."
        }

        // ----- WhatsApp -----
        REGEX_MENSAJE.find(original)?.let { m ->
            return apps.whatsapp(m.groupValues[1].trim(), m.groupValues[2].trim())
        }

        // ----- Llamadas -----
        Regex("^(?:llama|llamar|marca|marcale|llamale)\\s+a\\s+(.+)$").find(t)?.let {
            return apps.llamar(it.groupValues[1])
        }

        // ----- Compartir / editar en otras apps -----
        Regex("(ultima foto|ultima imagen|ultimo video|ultima captura).*(instagram|whatsapp|capcut|cap cut|canva|tiktok|tik tok|telegram|facebook)").find(t)?.let {
            val video = it.groupValues[1].contains("video")
            return apps.compartirUltimo(video, it.groupValues[2])
        }

        // ----- Alarmas y temporizadores -----
        if (Texto.contiene(t, "temporizador", "cronometro", "cuenta regresiva", "avisame en")) {
            val n = Texto.primerNumero(t) ?: return "¿De cuánto tiempo pongo el temporizador?"
            val seg = when {
                t.contains("hora") -> n * 3600
                t.contains("segundo") -> n
                else -> n * 60
            }
            return apps.temporizador(seg)
        }
        if (Texto.contiene(t, "alarma", "despiertame", "despertador")) {
            val hm = Texto.hora(t) ?: Regex("(\\d{1,2})(?::(\\d{2}))?").find(t)?.let {
                it.groupValues[1].toInt() to (it.groupValues[2].toIntOrNull() ?: 0)
            } ?: return "¿A qué hora pongo la alarma?"
            val etiqueta = Regex("(?:para|que diga)\\s+([a-z ]+)$").find(t)?.groupValues?.get(1)
            return apps.alarma(hm.first, hm.second, etiqueta)
        }

        // ----- Calendario -----
        if (Texto.contiene(t, "evento", "cita", "reunion", "recordatorio", "agenda", "calendario") &&
            Texto.contiene(t, "crea", "agrega", "anade", "pon", "agenda", "programa", "nueva", "nuevo", "recuerdame")) {
            val inicio = Texto.momento(t) ?: return "¿Para qué día y hora creo el evento?"
            val titulo = Regex("(?:llamad[oa]|titulad[oa]|sobre|que diga|de nombre)\\s+(.+?)(?=\\s+(?:hoy|mañana|manana|pasado|el|para el|a las|este|esta)\\b|$)",
                RegexOption.IGNORE_CASE).find(original)?.groupValues?.get(1)?.trim()
                ?: if (t.contains("reunion")) "Reunión" else if (t.contains("cita")) "Cita" else "Evento de Oráculo"
            return apps.evento(titulo.replaceFirstChar { it.uppercase() }, inicio)
        }

        // ----- Notas -----
        Regex("^(?:anota|apunta|toma nota|guarda una nota|nueva nota|crea una nota)(?:\\s+que)?[:,]?\\s+(.+)$", RegexOption.IGNORE_CASE)
            .find(original.trim())?.let {
                notas.agregar(it.groupValues[1])
                return "Anotado."
            }
        if (Texto.contiene(t, "mis notas", "lee las notas", "que notas", "lee notas")) {
            if (t.contains("borra") || t.contains("elimina")) {
                a.confirmar("¿Borrar todas las notas?", "Esto no se puede deshacer.") {
                    notas.borrarTodas()
                    a.responder("Borré tus notas.")
                }
                return null
            }
            val lista = notas.todas()
            if (lista.isEmpty()) return "No tienes notas todavía. Di: anota, y lo que quieras guardar."
            return "Tienes ${lista.size} notas. " + lista.takeLast(5).joinToString(". ") { it.substringAfter("— ") } + "."
        }

        // ----- Linterna -----
        if (Texto.contiene(t, "linterna", "flash", "lampara")) {
            return when {
                Texto.contiene(t, "apaga", "desactiva", "quita") -> sis.linterna(false)
                Texto.contiene(t, "enciende", "prende", "activa", "pon") -> sis.linterna(true)
                else -> sis.alternarLinterna()
            }
        }

        // ----- Brillo -----
        if (t.contains("brillo")) {
            val n = Texto.primerNumero(t)
            return when {
                t.contains("automatico") -> sis.brilloAutomatico()
                t.contains("maximo") || t.contains("todo") -> sis.brillo(100)
                t.contains("minimo") -> sis.brillo(5)
                n != null -> sis.brillo(n)
                Texto.contiene(t, "sube", "aumenta", "mas") -> sis.brillo(sis.brilloActual() + 20)
                Texto.contiene(t, "baja", "reduce", "menos") -> sis.brillo(sis.brilloActual() - 20)
                else -> "El brillo está al ${sis.brilloActual()} por ciento."
            }
        }

        // ----- Silencio, vibración, no molestar -----
        if (t.contains("no molestar")) {
            return sis.noMolestar(!Texto.contiene(t, "desactiva", "quita", "apaga"))
        }
        if (Texto.contiene(t, "modo silencio", "en silencio", "silencia el", "silencia mi", "silenciar")) {
            return if (Texto.contiene(t, "quita", "desactiva")) sis.modoTimbre(AudioManager.RINGER_MODE_NORMAL)
            else sis.modoTimbre(AudioManager.RINGER_MODE_SILENT)
        }
        if (Texto.contiene(t, "vibracion", "vibrar", "en vibrador")) return sis.modoTimbre(AudioManager.RINGER_MODE_VIBRATE)
        if (Texto.contiene(t, "modo normal", "activa el sonido", "quita el silencio")) return sis.modoTimbre(AudioManager.RINGER_MODE_NORMAL)

        // ----- Volumen -----
        if (Texto.contiene(t, "volumen", "sonido", "mas alto", "mas bajo")) {
            val (flujo, nombre) = when {
                Texto.contiene(t, "timbre", "llamada", "tono") -> AudioManager.STREAM_RING to "del timbre"
                t.contains("alarma") -> AudioManager.STREAM_ALARM to "de las alarmas"
                t.contains("notificacion") -> AudioManager.STREAM_NOTIFICATION to "de notificaciones"
                else -> AudioManager.STREAM_MUSIC to "multimedia"
            }
            val actual = sis.volumenActual(flujo)
            val n = Texto.primerNumero(t)
            return when {
                t.contains("maximo") || t.contains("todo") -> sis.volumen(flujo, 100, nombre)
                t.contains("minimo") -> sis.volumen(flujo, 10, nombre)
                Texto.contiene(t, "silencia", "quita el sonido", "a cero") -> sis.volumen(flujo, 0, nombre)
                n != null -> sis.volumen(flujo, n, nombre)
                Texto.contiene(t, "sube", "aumenta", "mas") -> sis.volumen(flujo, actual + 20, nombre)
                Texto.contiene(t, "baja", "reduce", "menos") -> sis.volumen(flujo, actual - 20, nombre)
                else -> "El volumen $nombre está al $actual por ciento."
            }
        }

        // ----- Fondo de pantalla -----
        if (Texto.contiene(t, "fondo", "wallpaper")) {
            val destino = when {
                Texto.contiene(t, "ambos", "las dos", "todas") -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                t.contains("bloqueo") -> WallpaperManager.FLAG_LOCK
                else -> WallpaperManager.FLAG_SYSTEM
            }
            if (Texto.contiene(t, "azar", "aleatori", "cualquier", "sorprendeme", "ultima foto")) {
                if (!a.tieneArchivos()) {
                    a.pedirAccesoArchivos()
                    return "Necesito acceso a tus archivos. Actívalo y vuelve a pedírmelo."
                }
                val foto = (if (t.contains("ultima")) sis.ultimaFoto() else sis.fotoAlAzar())
                    ?: return "No encontré fotos en tu celular."
                sis.ponerFondo(foto, destino) { a.responder(it) }
                return "Cambiando el fondo…"
            }
            a.elegirImagenParaFondo(destino)
            return "Elige la imagen para tu fondo."
        }

        // ----- Rotación -----
        if (Texto.contiene(t, "rotacion", "girar la pantalla", "auto girar")) {
            return sis.rotacion(!Texto.contiene(t, "desactiva", "bloquea", "quita", "apaga"))
        }

        // ----- Audífonos, parlantes y pantallas -----
        if (Texto.contiene(t, "transmite", "transmitir", "proyecta", "chromecast", "duplica la pantalla")) return dispositivos.transmitir()
        if (Texto.contiene(t, "salida de audio", "cambia el audio", "sonido en el parlante", "sonido por el parlante", "musica en el parlante")) return dispositivos.cambiarSalida()
        if (Texto.contiene(t, "conecta mis audifonos", "conecta los audifonos", "conecta el parlante", "conecta mi parlante", "conectar audifonos", "conecta mis auriculares")) return dispositivos.conectar()
        if (Texto.contiene(t, "que dispositivos", "que esta conectado", "que tengo conectado", "dispositivos conectados", "aparatos conectados")) {
            return dispositivos.estado()
        }

        // ----- Memoria de la conversación -----
        if (Texto.contiene(t, "olvida la conversacion", "nueva conversacion", "empecemos de nuevo")) {
            cerebro.olvidar()
            return "Empecemos de nuevo. ¿Qué deseas saber?"
        }

        // ----- Conexiones que Android no deja cambiar -----
        if (Texto.contiene(t, "wifi", "wi fi")) return sis.panel("wifi")
        if (t.contains("bluetooth")) return sis.panel("bluetooth")
        if (t.contains("datos moviles")) return sis.panel("datos")
        if (Texto.contiene(t, "ubicacion", "gps")) return sis.panel("ubicacion")
        if (t.contains("modo avion")) return sis.panel("avion")

        // ----- Información -----
        if (Texto.contiene(t, "bateria", "carga tengo", "cuanta carga")) return sis.bateria()
        if (Texto.contiene(t, "que hora", "la hora")) {
            return "Son las " + SimpleDateFormat("H:mm", Locale("es")).format(Date()) + "."
        }
        if (Texto.contiene(t, "que dia", "la fecha", "que fecha")) {
            return "Hoy es " + SimpleDateFormat("EEEE d 'de' MMMM", Locale("es")).format(Date()) + "."
        }

        // ----- Archivos y fotos -----
        val ordenar = Texto.contiene(t, "ordena", "organiza", "acomoda", "limpia")
        if (ordenar && Texto.contiene(t, "foto", "galeria", "imagen", "captura")) return planear { archivos.planFotos() }
        if (ordenar && Texto.contiene(t, "descarga", "archivo")) return planear { archivos.planDescargas() }
        if (Texto.contiene(t, "repetid", "duplicad")) return planear { archivos.planRepetidos() }
        if (Texto.contiene(t, "espacio", "mas pesa", "mas grande", "mas ocupa")) {
            if (!a.tieneArchivos()) { a.pedirAccesoArchivos(); return "Necesito acceso a tus archivos. Actívalo y vuelve a pedírmelo." }
            Thread { a.responder(archivos.masGrandes()) }.start()
            return "Revisando tu almacenamiento…"
        }

        // ----- Acciones de pantalla (requieren Accesibilidad) -----
        val acc = OraculoAccesibilidad.instancia
        if (Texto.contiene(t, "captura de pantalla", "pantallazo", "screenshot")) {
            if (acc == null) return pedirAccesibilidad()
            a.moveTaskToBack(true)
            principal.postDelayed({ acc.accion(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }, 900)
            return "Capturando."
        }
        if (Texto.contiene(t, "bloquea la pantalla", "bloquea el celular", "bloquea el telefono", "apaga la pantalla")) {
            if (acc == null) return pedirAccesibilidad()
            acc.accion(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            return "Bloqueando."
        }
        if (Texto.contiene(t, "abre las notificaciones", "muestra las notificaciones", "baja las notificaciones")) {
            if (acc == null) return pedirAccesibilidad()
            acc.accion(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            return "Aquí están tus notificaciones."
        }
        Regex("^(?:toca|pulsa|presiona|dale a|dale click a)\\s+(?:en\\s+)?(.+)$", RegexOption.IGNORE_CASE).find(original.trim())?.let {
            if (acc == null) return pedirAccesibilidad()
            return if (acc.tocarTexto(it.groupValues[1].trim())) "Hecho." else "No encontré ${it.groupValues[1]} en la pantalla."
        }
        if (Texto.contiene(t, "pantalla de inicio", "ve al inicio", "escritorio")) {
            a.irAlInicio()
            return "Listo."
        }

        // ----- Búsquedas -----
        Regex("^busca(?:r)?\\s+(.+?)\\s+en\\s+youtube$").find(t)?.let { return apps.buscarYoutube(it.groupValues[1]) }
        Regex("^(?:busca|buscar|googlea|investiga)\\s+(?:en (?:google|internet)\\s+)?(.+)$").find(t)?.let {
            return apps.buscarWeb(it.groupValues[1])
        }

        // ----- Abrir apps -----
        Regex("^(?:abre|abrir|abreme|inicia|lanza|ejecuta|entra a|entra en|ve a|muestrame)\\s+(.+)$").find(t)?.let {
            return apps.abrir(it.groupValues[1])
        }

        // ----- Todo lo demás: la IA -----
        if (cerebro.tieneClave()) return preguntarIA(original)
        if (Texto.contiene(t, "hola", "buenas", "buenos dias")) return "Aquí estoy. ¿Qué deseas saber o hacer?"
        if (Texto.contiene(t, "gracias")) return "Siempre a tu servicio."
        if (Texto.contiene(t, "quien eres", "como te llamas")) {
            return "Soy Oráculo, el cuervo que guarda tu pensamiento y tu memoria. Dime qué necesitas."
        }
        return "No conozco esa orden. Si me conectas a Gemini en Permisos, podré responder cualquier pregunta."
    }

    /** Envía la frase a Gemini y ejecuta las acciones que proponga. */
    private fun preguntarIA(original: String): String? {
        a.ponerPensando()
        Thread {
            val r = cerebro.preguntar(original)
            a.responder(r.texto)
            r.acciones.forEachIndexed { i, orden ->
                principal.postDelayed({
                    val extra = una(orden)
                    if (extra != null && !extra.startsWith("Revisando") && !extra.startsWith("Cambiando")) a.mostrarNota(extra)
                }, 600L + i * 1500L)
            }
        }.start()
        return null
    }

    private fun planear(hacerPlan: () -> Archivos.Plan): String {
        if (!a.tieneArchivos()) {
            a.pedirAccesoArchivos()
            return "Necesito acceso a tus archivos. Actívalo y vuelve a pedírmelo."
        }
        Thread {
            val plan = hacerPlan()
            if (plan.movimientos.isEmpty()) {
                a.responder(plan.resumen)
                return@Thread
            }
            a.runOnUiThread {
                a.responder(plan.resumen + " ¿Lo hago?")
                a.confirmar("¿Ordenar ahora?", plan.resumen) {
                    a.responder("Ordenando…")
                    Thread { a.responder(archivos.ejecutar(plan)) }.start()
                }
            }
        }.start()
        return "Revisando tus archivos…"
    }

    private fun pedirAccesibilidad(): String {
        a.pedirAccesibilidad()
        return "Para eso activa Oráculo en Accesibilidad y vuelve a pedírmelo."
    }

    companion object {
        /** "manda a Mamá: llego en 20", "dile a Juan que ya voy", "envía un whatsapp a 987654321 diciendo hola". */
        val REGEX_MENSAJE = Regex(
            "^(?:m[aá]nda(?:le)?|env[ií]a(?:le)?|escr[ií]be(?:le)?|dile)\\s+(?:un\\s+)?(?:mensaje\\s+|whatsapp\\s+|wasap\\s+)?(?:por\\s+whatsapp\\s+)?a\\s+(.+?)(?:\\s+por\\s+whatsapp)?\\s*(?::|,|\\s+que\\s+|\\s+diciendo\\s+|\\s+diciendole\\s+)\\s*(.+)$",
            RegexOption.IGNORE_CASE
        )
    }
}
