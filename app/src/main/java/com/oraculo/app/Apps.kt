package com.oraculo.app

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings

/** Abre apps y se conecta con WhatsApp, Instagram, CapCut, Canva, calendario, alarmas… */
class Apps(private val a: MainActivity) {

    private val pm: PackageManager = a.packageManager

    private val paquetes = mapOf(
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "wasap" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "instagram" to listOf("com.instagram.android"),
        "capcut" to listOf("com.lemon.lvoverseas"),
        "cap cut" to listOf("com.lemon.lvoverseas"),
        "canva" to listOf("com.canva.editor"),
        "youtube" to listOf("com.google.android.youtube"),
        "spotify" to listOf("com.spotify.music"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "tik tok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "facebook" to listOf("com.facebook.katana"),
        "messenger" to listOf("com.facebook.orca"),
        "telegram" to listOf("org.telegram.messenger"),
        "gmail" to listOf("com.google.android.gm"),
        "chrome" to listOf("com.android.chrome"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "keep" to listOf("com.google.android.keep"),
        "google maps" to listOf("com.google.android.apps.maps"),
        "drive" to listOf("com.google.android.apps.docs")
    )

    private val categorias = mapOf(
        "calendario" to Intent.CATEGORY_APP_CALENDAR,
        "agenda" to Intent.CATEGORY_APP_CALENDAR,
        "galeria" to Intent.CATEGORY_APP_GALLERY,
        "fotos" to Intent.CATEGORY_APP_GALLERY,
        "calculadora" to Intent.CATEGORY_APP_CALCULATOR,
        "contactos" to Intent.CATEGORY_APP_CONTACTS,
        "mensajes" to Intent.CATEGORY_APP_MESSAGING,
        "musica" to Intent.CATEGORY_APP_MUSIC,
        "correo" to Intent.CATEGORY_APP_EMAIL,
        "navegador" to Intent.CATEGORY_APP_BROWSER,
        "internet" to Intent.CATEGORY_APP_BROWSER,
        "mapas" to Intent.CATEGORY_APP_MAPS
    )

    fun instalado(pkg: String) = pm.getLaunchIntentForPackage(pkg) != null

    private fun paqueteDe(nombre: String): String? = paquetes[nombre]?.firstOrNull { instalado(it) }

    /** Abre una app por su nombre hablado. */
    fun abrir(nombreHablado: String): String {
        val n = Texto.normalizar(nombreHablado).removePrefix("la app ").removePrefix("app ")
            .removePrefix("el ").removePrefix("la ").trim()
        if (n.isEmpty()) return "¿Qué app quieres que abra?"

        when {
            n.contains("camara") -> return lanzar(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "la cámara")
            n.contains("ajustes") || n.contains("configuracion") -> return lanzar(Intent(Settings.ACTION_SETTINGS), "la configuración")
            n.contains("alarmas") || n == "reloj" -> return lanzar(Intent(AlarmClock.ACTION_SHOW_ALARMS), "el reloj")
        }
        paquetes.keys.firstOrNull { n.contains(it) }?.let { clave ->
            val pkg = paqueteDe(clave) ?: return "No encontré $clave instalado."
            return lanzar(pm.getLaunchIntentForPackage(pkg)!!, clave)
        }
        categorias.entries.firstOrNull { n.contains(it.key) }?.let { (clave, cat) ->
            val i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, cat)
            return lanzar(i, clave)
        }
        // Busca entre todas las apps instaladas
        val lanzador = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(lanzador, 0)
        val elegida = apps.firstOrNull { Texto.normalizar(it.loadLabel(pm).toString()) == n }
            ?: apps.firstOrNull { Texto.normalizar(it.loadLabel(pm).toString()).contains(n) }
            ?: apps.firstOrNull { n.contains(Texto.normalizar(it.loadLabel(pm).toString())) }
            ?: return "No encontré ninguna app llamada $nombreHablado."
        val intent = pm.getLaunchIntentForPackage(elegida.activityInfo.packageName)
            ?: return "No puedo abrir esa app."
        return lanzar(intent, elegida.loadLabel(pm).toString())
    }

    private fun lanzar(i: Intent, nombre: String): String =
        if (a.abrir(i)) "Abriendo $nombre." else "No pude abrir $nombre."

    // ---------- Contactos ----------
    fun tieneContactos() = a.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Devuelve (nombre, número) del contacto que más se parezca. */
    fun buscarContacto(nombre: String): Pair<String, String>? {
        val limpio = nombre.trim()
        val soloDigitos = limpio.replace(Regex("[^0-9+]"), "")
        if (soloDigitos.length >= 6) return limpio to soloDigitos
        if (!tieneContactos()) return null
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(limpio))
        a.contentResolver.query(uri, arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        ), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) to c.getString(1)
        }
        return null
    }

    private fun numeroInternacional(numero: String): String {
        var n = numero.replace(Regex("[^0-9+]"), "")
        if (n.startsWith("+")) return n.substring(1)
        if (n.startsWith("00")) return n.substring(2)
        n = n.trimStart('0')
        val pais = a.prefs.getString("pais", "51") ?: "51"
        return if (n.length <= 10) pais + n else n
    }

    // ---------- WhatsApp ----------
    fun whatsapp(destinatario: String, mensaje: String): String {
        if (!tieneContactos() && destinatario.replace(Regex("[^0-9]"), "").length < 6) {
            a.pedirPermisos(arrayOf(Manifest.permission.READ_CONTACTS))
            return "Necesito permiso para ver tus contactos. Acéptalo y vuelve a pedírmelo."
        }
        val (nombre, numero) = buscarContacto(destinatario)
            ?: return "No encontré a $destinatario en tus contactos."
        val pkg = paqueteDe("whatsapp") ?: return "No encontré WhatsApp instalado."
        val url = "https://wa.me/${numeroInternacional(numero)}?text=${Uri.encode(mensaje)}"
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
        val autoEnvio = a.prefs.getBoolean("autoenvio", false) && OraculoAccesibilidad.activo()
        if (autoEnvio) OraculoAccesibilidad.envioPendienteHasta = System.currentTimeMillis() + 15000
        if (!a.abrir(i)) return "No pude abrir WhatsApp."
        return if (autoEnvio) "Enviando a $nombre por WhatsApp."
        else "Dejé el mensaje listo para $nombre. Solo toca enviar."
    }

    fun llamar(destinatario: String): String {
        if (!tieneContactos() && destinatario.replace(Regex("[^0-9]"), "").length < 6) {
            a.pedirPermisos(arrayOf(Manifest.permission.READ_CONTACTS))
            return "Necesito permiso para ver tus contactos. Acéptalo y vuelve a pedírmelo."
        }
        val (nombre, numero) = buscarContacto(destinatario)
            ?: return "No encontré a $destinatario en tus contactos."
        a.abrir(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(numero))))
        return "Marcando a $nombre. Toca llamar."
    }

    // ---------- Compartir fotos y videos con Instagram, CapCut, Canva, WhatsApp ----------
    fun ultimoMedio(video: Boolean): Uri? {
        val col = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        a.contentResolver.query(col, arrayOf(MediaStore.MediaColumns._ID), null, null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { c ->
            if (c.moveToFirst()) return Uri.withAppendedPath(col, c.getLong(0).toString())
        }
        return null
    }

    fun compartirUltimo(video: Boolean, app: String): String {
        if (!a.tieneArchivos()) {
            a.pedirAccesoArchivos()
            return "Necesito acceso a tus archivos. Actívalo y vuelve a pedírmelo."
        }
        val uri = ultimoMedio(video) ?: return "No encontré ningún ${if (video) "video" else "foto"}."
        val pkg = paqueteDe(app) ?: return "No encontré $app instalado."
        val i = Intent(Intent.ACTION_SEND)
            .setType(if (video) "video/*" else "image/*")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .setPackage(pkg)
        return if (a.abrir(i)) "Enviando ${if (video) "tu último video" else "tu última foto"} a $app."
        else "No pude enviarlo a $app."
    }

    // ---------- Alarmas, temporizadores y calendario ----------
    fun alarma(hora: Int, minuto: Int, etiqueta: String?): String {
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hora)
            .putExtra(AlarmClock.EXTRA_MINUTES, minuto)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (!etiqueta.isNullOrBlank()) i.putExtra(AlarmClock.EXTRA_MESSAGE, etiqueta)
        return if (a.abrir(i)) "Alarma lista para las $hora:${"%02d".format(minuto)}." else "No encontré una app de alarmas."
    }

    fun temporizador(segundos: Int): String {
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, segundos)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        val texto = if (segundos >= 60) "${segundos / 60} minutos" else "$segundos segundos"
        return if (a.abrir(i)) "Temporizador de $texto en marcha." else "No encontré una app de temporizador."
    }

    fun evento(titulo: String, inicio: Long): String {
        val i = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, inicio)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, inicio + 60 * 60 * 1000)
            .putExtra(CalendarContract.Events.TITLE, titulo)
        return if (a.abrir(i)) "Preparé el evento $titulo. Revisa y toca guardar." else "No encontré un calendario."
    }

    fun buscarWeb(consulta: String): String {
        val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, consulta)
        if (a.abrir(i)) return "Buscando $consulta."
        a.abrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(consulta))))
        return "Buscando $consulta."
    }

    fun buscarYoutube(consulta: String): String {
        val i = Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", consulta)
        if (a.abrir(i)) return "Buscando $consulta en YouTube."
        a.abrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(consulta))))
        return "Buscando $consulta en YouTube."
    }
}
