package com.oraculo.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {

    enum class Pagina { INICIO, APPS, CELULAR, ARCHIVOS, PERMISOS }

    lateinit var prefs: SharedPreferences
    private lateinit var voz: Voz
    private lateinit var motor: Motor
    private var reconocedor: SpeechRecognizer? = null
    private var escuchando = false
    private var pulso: ValueAnimator? = null
    private var destinoFondo = 0
    private var pagina = Pagina.INICIO

    private lateinit var estado: TextView
    private lateinit var frase: TextView
    private lateinit var respuesta: TextView
    private lateinit var titulo: TextView
    private lateinit var paginaInicio: View
    private lateinit var paginaLista: ScrollView
    private lateinit var lista: LinearLayout
    private lateinit var barra: LinearLayout
    private lateinit var entrada: EditText
    private lateinit var emblema: View
    private lateinit var aura: View

    private val dorado = Color.parseColor("#D4A84B")
    private val negro = Color.parseColor("#070605")
    private val suave = Color.parseColor("#A89F8E")
    private val claro = Color.parseColor("#F3EEE4")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("oraculo", Context.MODE_PRIVATE)
        voz = Voz(this)
        motor = Motor(this)

        estado = findViewById(R.id.estado)
        frase = findViewById(R.id.frase)
        respuesta = findViewById(R.id.respuesta)
        titulo = findViewById(R.id.tituloPagina)
        paginaInicio = findViewById(R.id.paginaInicio)
        paginaLista = findViewById(R.id.paginaLista)
        lista = findViewById(R.id.listaContenido)
        barra = findViewById(R.id.barra)
        entrada = findViewById(R.id.entrada)
        emblema = findViewById(R.id.emblema)
        aura = findViewById(R.id.aura)

        findViewById<TextView>(R.id.saludo).text = saludo()
        findViewById<ImageButton>(R.id.botonMic).setOnClickListener { alternarEscucha() }
        findViewById<View>(R.id.emblemaContenedor).setOnClickListener { alternarEscucha() }
        findViewById<ImageButton>(R.id.botonPermisos).setOnClickListener { mostrarPagina(Pagina.PERMISOS) }
        entrada.setOnEditorActionListener { _, accion, _ ->
            if (accion == EditorInfo.IME_ACTION_SEND || accion == EditorInfo.IME_ACTION_DONE) {
                val texto = entrada.text.toString().trim()
                if (texto.isNotEmpty()) { entrada.setText(""); procesar(texto) }
                true
            } else false
        }

        armarSugerencias()
        armarBarra()
        mostrarPagina(Pagina.INICIO)

        if (prefs.getBoolean("primera_vez", true)) {
            prefs.edit().putBoolean("primera_vez", false).apply()
            responder("Bienvenido. Soy Oráculo. Toca el cuervo y háblame. Para empezar, revisa los permisos en el botón de arriba.")
        }
        if (intent?.action == Intent.ACTION_ASSIST) emblema.post { alternarEscucha() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_ASSIST && !escuchando) alternarEscucha()
    }

    override fun onResume() {
        super.onResume()
        if (pagina == Pagina.PERMISOS) mostrarPagina(Pagina.PERMISOS)
    }

    override fun onDestroy() {
        reconocedor?.destroy()
        voz.cerrar()
        super.onDestroy()
    }

    private fun saludo(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Buenos días"
        in 12..18 -> "Buenas tardes"
        else -> "Buenas noches"
    }

    // ================= Voz → texto =================

    private fun alternarEscucha() {
        if (escuchando) { reconocedor?.stopListening(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pedirPermisos(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        voz.detener()
        if (pagina != Pagina.INICIO) mostrarPagina(Pagina.INICIO)
        val intento = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, idioma())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Oráculo te escucha")
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            try { startActivityForResult(intento, PEDIDO_VOZ) }
            catch (e: ActivityNotFoundException) { responder("Este celular no tiene reconocimiento de voz. Instala la app de Google.") }
            return
        }
        val r = reconocedor ?: SpeechRecognizer.createSpeechRecognizer(this).also { reconocedor = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { ponerEscuchando(true) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                aura.alpha = (0.35f + rmsdB.coerceIn(0f, 10f) / 15f).coerceAtMost(1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { estado.text = "PENSANDO…" }
            override fun onError(error: Int) {
                ponerEscuchando(false)
                estado.text = if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    "NO TE ESCUCHÉ. TOCA DE NUEVO" else "TOCA EL CUERVO PARA HABLAR"
            }
            override fun onResults(results: Bundle?) {
                ponerEscuchando(false)
                val texto = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!texto.isNullOrBlank()) procesar(texto)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { frase.text = "“$it”" }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(intento)
    }

    private fun idioma(): String {
        val l = Locale.getDefault()
        return if (l.language == "es") l.toLanguageTag() else "es-419"
    }

    private fun ponerEscuchando(si: Boolean) {
        escuchando = si
        estado.text = if (si) "ESCUCHANDO…" else "TOCA EL CUERVO PARA HABLAR"
        pulso?.cancel()
        if (si) {
            aura.alpha = 0.6f
            pulso = ObjectAnimator.ofFloat(emblema, View.SCALE_X, 1f, 1.05f).apply {
                duration = 900
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener { emblema.scaleY = emblema.scaleX }
                start()
            }
        } else {
            aura.alpha = 0f
            emblema.scaleX = 1f
            emblema.scaleY = 1f
        }
    }

    private fun procesar(texto: String) {
        if (pagina != Pagina.INICIO) mostrarPagina(Pagina.INICIO)
        frase.text = "“$texto”"
        respuesta.text = ""
        motor.ejecutar(texto)
    }

    /** Oráculo responde en pantalla y en voz alta. */
    fun responder(texto: String) {
        runOnUiThread {
            respuesta.text = texto
            voz.hablar(texto)
        }
    }

    // ================= Ayudas para el motor =================

    /** Abre otra pantalla o app. Devuelve false si no existe. */
    fun abrir(i: Intent): Boolean = try {
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false }

    fun irAlInicio() {
        abrir(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
    }

    fun pedirPermisos(permisos: Array<String>) = requestPermissions(permisos, PEDIDO_PERMISOS)

    fun tieneArchivos() = Environment.isExternalStorageManager()

    fun pedirAccesoArchivos() {
        if (!abrir(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))))
            abrir(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    }

    fun pedirAccesibilidad() {
        abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun accesibilidadActiva(): Boolean {
        val nombre = ComponentName(this, OraculoAccesibilidad::class.java).flattenToString()
        val activos = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        return activos.split(':').any { it.equals(nombre, ignoreCase = true) }
    }

    fun confirmar(tituloTexto: String, mensaje: String, siAcepta: () -> Unit) {
        runOnUiThread {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(tituloTexto)
                .setMessage(mensaje)
                .setPositiveButton("Sí, hazlo") { _, _ -> siAcepta() }
                .setNegativeButton("Cancelar") { _, _ -> responder("Cancelado.") }
                .show()
        }
    }

    fun elegirImagenParaFondo(destino: Int) {
        destinoFondo = destino
        try {
            startActivityForResult(Intent(MediaStore.ACTION_PICK_IMAGES), PEDIDO_FONDO)
        } catch (e: ActivityNotFoundException) {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), PEDIDO_FONDO)
        }
    }

    @Deprecated("API de Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            PEDIDO_FONDO -> data.data?.let { uri ->
                Sistema(this).ponerFondo(uri, destinoFondo) { responder(it) }
            }
            PEDIDO_VOZ -> data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { procesar(it) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (pagina == Pagina.PERMISOS) mostrarPagina(Pagina.PERMISOS)
        if (permissions.contains(Manifest.permission.RECORD_AUDIO) &&
            grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) alternarEscucha()
    }

    // ================= Interfaz =================

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun armarSugerencias() {
        val cont = findViewById<LinearLayout>(R.id.sugerencias)
        listOf(
            "Linterna" to "enciende la linterna",
            "Alarma 7:00" to "pon una alarma a las 7",
            "Ordenar fotos" to "ordena mis fotos por mes"
        ).forEach { (etiqueta, orden) ->
            val chip = TextView(this).apply {
                text = etiqueta
                setTextColor(Color.parseColor("#EAD7A8"))
                textSize = 13f
                setBackgroundResource(R.drawable.chip)
                setPadding(dp(14), dp(9), dp(14), dp(9))
                setOnClickListener { procesar(orden) }
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.marginStart = dp(4); lp.marginEnd = dp(4)
            cont.addView(chip, lp)
        }
    }

    private val pestanas = listOf(
        Triple(Pagina.INICIO, "Inicio", R.drawable.ic_inicio),
        Triple(Pagina.APPS, "Apps", R.drawable.ic_apps),
        Triple(Pagina.CELULAR, "Celular", R.drawable.ic_celular),
        Triple(Pagina.ARCHIVOS, "Archivos", R.drawable.ic_archivos)
    )

    private fun armarBarra() {
        barra.removeAllViews()
        for ((p, nombre, icono) in pestanas) {
            val activa = p == pagina
            val color = if (activa) negro else suave
            val boton = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                if (activa) setBackgroundResource(R.drawable.pestana_activa)
                contentDescription = nombre
                setOnClickListener { mostrarPagina(p) }
                addView(ImageView(context).apply {
                    setImageResource(icono)
                    setColorFilter(color)
                }, LinearLayout.LayoutParams(dp(20), dp(20)))
                addView(TextView(context).apply {
                    text = nombre
                    textSize = 11f
                    setTextColor(color)
                    gravity = Gravity.CENTER
                })
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            lp.marginStart = dp(2); lp.marginEnd = dp(2)
            barra.addView(boton, lp)
        }
    }

    fun mostrarPagina(p: Pagina) {
        runOnUiThread {
            pagina = p
            armarBarra()
            if (p == Pagina.INICIO) {
                titulo.text = "ORÁCULO"
                paginaInicio.visibility = View.VISIBLE
                paginaLista.visibility = View.GONE
                return@runOnUiThread
            }
            paginaInicio.visibility = View.GONE
            paginaLista.visibility = View.VISIBLE
            lista.removeAllViews()
            when (p) {
                Pagina.APPS -> {
                    titulo.text = "Apps"
                    subtitulo("Toca un ejemplo o díselo a Oráculo con tus palabras.")
                    tarjeta("WhatsApp", "“Manda a Mamá: llego en 20 minutos”") { procesar("manda a mamá: llego en 20 minutos") }
                    tarjeta("Instagram", "“Comparte mi última foto en Instagram”") { procesar("comparte mi última foto en instagram") }
                    tarjeta("CapCut", "“Edita mi último video en CapCut”") { procesar("edita mi último video en capcut") }
                    tarjeta("Canva", "“Manda mi última foto a Canva”") { procesar("manda mi última foto a canva") }
                    tarjeta("Calendario", "“Crea una reunión mañana a las 9”") { procesar("crea una reunión mañana a las 9") }
                    tarjeta("Notas", "“Anota comprar pan” · “Lee mis notas”") { procesar("lee mis notas") }
                    tarjeta("Alarmas", "“Pon una alarma a las 6 y media”") { procesar("pon una alarma a las 6 y media") }
                    tarjeta("Cualquier app", "“Abre Spotify”, “Abre YouTube”, “Busca recetas en YouTube”") { procesar("abre youtube") }
                }
                Pagina.CELULAR -> {
                    titulo.text = "Celular"
                    subtitulo("Pídelo con la voz o toca una opción.")
                    tarjeta("Brillo", "“Sube el brillo” · “Brillo al 30”") { procesar("sube el brillo") }
                    tarjeta("Volumen", "“Volumen al máximo” · “Baja el volumen del timbre”") { procesar("sube el volumen") }
                    tarjeta("Linterna", "“Enciende la linterna” · “Apágala”") { procesar("linterna") }
                    tarjeta("No molestar", "“Activa no molestar” · “Pon modo silencio”") { procesar("activa no molestar") }
                    tarjeta("Fondo de pantalla", "“Cambia el fondo por una foto al azar”") { procesar("cambia el fondo por una foto al azar") }
                    tarjeta("Rotación", "“Bloquea la rotación” · “Activa la rotación”") { procesar("activa la rotación") }
                    tarjeta("Wi-Fi y Bluetooth", "Te abre el control para que lo toques") { procesar("wifi") }
                    tarjeta("Batería", "“¿Cuánta batería tengo?”") { procesar("cuánta batería tengo") }
                }
                Pagina.ARCHIVOS -> {
                    titulo.text = "Archivos"
                    subtitulo("Oráculo siempre te pregunta antes de mover algo. Nunca borra nada.")
                    tarjeta("Ordenar fotos por mes", "Crea carpetas por mes en Pictures/Oraculo") { procesar("ordena mis fotos por mes") }
                    tarjeta("Ordenar descargas", "Separa imágenes, videos, documentos y apps") { procesar("ordena mis descargas") }
                    tarjeta("Buscar repetidos", "Mueve las copias a Oraculo/Papelera") { procesar("busca archivos repetidos") }
                    tarjeta("¿Qué ocupa más espacio?", "Los 5 archivos más pesados") { procesar("qué ocupa más espacio") }
                }
                Pagina.PERMISOS -> armarPermisos()
                Pagina.INICIO -> {}
            }
            paginaLista.scrollTo(0, 0)
        }
    }

    private fun subtitulo(texto: String) {
        lista.addView(TextView(this).apply {
            text = texto
            textSize = 14f
            setTextColor(suave)
            setPadding(0, 0, 0, dp(14))
        })
    }

    private fun tarjeta(tituloTexto: String, detalle: String, estadoTexto: String? = null, alTocar: () -> Unit) {
        val fila = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.tarjeta)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            minimumHeight = dp(64)
            isClickable = true
            setOnClickListener { alTocar() }
        }
        val textos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textos.addView(TextView(this).apply {
            text = tituloTexto
            textSize = 16f
            setTextColor(claro)
            paint.isFakeBoldText = true
        })
        textos.addView(TextView(this).apply {
            text = detalle
            textSize = 13f
            setTextColor(suave)
            setPadding(0, dp(3), 0, 0)
        })
        fila.addView(textos, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (estadoTexto != null) {
            fila.addView(TextView(this).apply {
                text = estadoTexto
                textSize = 13f
                setTextColor(if (estadoTexto.startsWith("Activ")) dorado else claro)
                paint.isFakeBoldText = true
            })
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(10)
        lista.addView(fila, lp)
    }

    private fun armarPermisos() {
        titulo.text = "Permisos"
        subtitulo("Activa lo que quieras que Oráculo pueda hacer. Toca cada uno.")
        val sis = Sistema(this)
        fun est(ok: Boolean) = if (ok) "Activado" else "Activar"
        fun perm(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

        tarjeta("Micrófono", "Para escucharte", est(perm(Manifest.permission.RECORD_AUDIO))) {
            pedirPermisos(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
        tarjeta("Contactos", "Para mandar WhatsApp y llamar por nombre", est(perm(Manifest.permission.READ_CONTACTS))) {
            pedirPermisos(arrayOf(Manifest.permission.READ_CONTACTS))
        }
        tarjeta("Ajustes del sistema", "Brillo y rotación", est(sis.puedeEscribirAjustes())) { sis.pedirPermisoAjustes() }
        tarjeta("No molestar", "Modo silencio y no molestar", est(sis.tieneNoMolestar())) { sis.pedirNoMolestar() }
        tarjeta("Archivos y fotos", "Ordenar fotos, descargas y cambiar el fondo", est(tieneArchivos())) { pedirAccesoArchivos() }
        tarjeta("Accesibilidad", "Tocar botones por ti, capturas y bloquear pantalla", est(accesibilidadActiva())) { pedirAccesibilidad() }

        val auto = prefs.getBoolean("autoenvio", false)
        tarjeta("Enviar WhatsApp solo", "Con Accesibilidad, Oráculo toca Enviar por ti", if (auto) "Activado" else "Apagado") {
            prefs.edit().putBoolean("autoenvio", !auto).apply()
            mostrarPagina(Pagina.PERMISOS)
        }
        tarjeta("Voz con eco", "Voz grave con eco de sala grande", if (voz.conEco) "Activado" else "Apagado") {
            voz.conEco = !voz.conEco
            mostrarPagina(Pagina.PERMISOS)
            voz.hablar("Así suena mi voz.")
        }
        tarjeta("Cambiar voz", "Prueba otra voz en español del celular", "Probar") {
            val nombre = voz.siguienteVoz()
            voz.hablar("Esta es mi nueva voz.")
            respuesta.text = nombre
        }
        tarjeta("Código de país", "Para números de WhatsApp sin código (Perú = 51)", "+" + (prefs.getString("pais", "51") ?: "51")) {
            val campo = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(prefs.getString("pais", "51"))
            }
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Código de país")
                .setView(campo)
                .setPositiveButton("Guardar") { _, _ ->
                    val v = campo.text.toString().filter { it.isDigit() }
                    if (v.isNotEmpty()) prefs.edit().putString("pais", v).apply()
                    mostrarPagina(Pagina.PERMISOS)
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        tarjeta("Usar como asistente", "Abrir Oráculo al mantener presionado Inicio", "Configurar") {
            if (!abrir(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))) abrir(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }
    }

    companion object {
        private const val PEDIDO_PERMISOS = 1
        private const val PEDIDO_FONDO = 2
        private const val PEDIDO_VOZ = 3
    }
}
