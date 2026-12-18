package com.oraculo.app

import android.media.MediaScannerConnection
import android.os.Environment
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ordena fotos y archivos. Nunca borra: lo repetido va a una carpeta "Oraculo/Papelera". */
class Archivos(private val a: MainActivity) {

    private val raiz: File = Environment.getExternalStorageDirectory()
    private val fotosExt = setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "dng")
    private val videoExt = setOf("mp4", "mov", "3gp", "mkv", "webm")

    /** Un movimiento planeado: de → a. */
    data class Plan(val movimientos: List<Pair<File, File>>, val resumen: String)

    private fun destinoLibre(carpeta: File, nombre: String): File {
        var f = File(carpeta, nombre)
        var n = 1
        while (f.exists()) {
            f = File(carpeta, nombre.substringBeforeLast('.') + "_$n." + nombre.substringAfterLast('.', "dat"))
            n++
        }
        return f
    }

    private fun ignorar(f: File) = f.name.startsWith(".") || f.name == "Android"

    // ---------- Fotos por mes ----------
    fun planFotos(): Plan {
        val mes = SimpleDateFormat("yyyy-MM", Locale.US)
        val base = File(raiz, "Pictures/Oraculo")
        val origenes = listOf(
            File(raiz, "DCIM/Camera") to false,
            File(raiz, "DCIM/Screenshots") to true,
            File(raiz, "Pictures/Screenshots") to true
        )
        val movs = mutableListOf<Pair<File, File>>()
        val conteo = sortedMapOf<String, Int>()
        for ((carpeta, esCaptura) in origenes) {
            carpeta.listFiles()?.filter { it.isFile && !ignorar(it) }?.forEach { f ->
                val ext = f.extension.lowercase()
                if (ext !in fotosExt && ext !in videoExt) return@forEach
                val sub = if (esCaptura) "Capturas" else mes.format(Date(f.lastModified()))
                val destino = File(base, sub)
                movs += f to File(destino, f.name)
                conteo[sub] = (conteo[sub] ?: 0) + 1
            }
        }
        val resumen = if (movs.isEmpty()) "No encontré fotos nuevas para ordenar."
        else "Voy a mover ${movs.size} fotos y videos a ${conteo.size} carpetas dentro de Pictures/Oraculo: " +
            conteo.entries.take(6).joinToString(", ") { "${it.key} (${it.value})" } +
            if (conteo.size > 6) "…" else "."
        return Plan(movs, resumen)
    }

    // ---------- Descargas por tipo ----------
    fun planDescargas(): Plan {
        val dl = File(raiz, Environment.DIRECTORY_DOWNLOADS)
        val tipos = mapOf(
            "Imagenes" to fotosExt,
            "Videos" to videoExt,
            "Musica" to setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus"),
            "Documentos" to setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "odt"),
            "Apps" to setOf("apk", "xapk", "apks"),
            "Comprimidos" to setOf("zip", "rar", "7z", "tar", "gz")
        )
        val movs = mutableListOf<Pair<File, File>>()
        val conteo = sortedMapOf<String, Int>()
        dl.listFiles()?.filter { it.isFile && !ignorar(it) }?.forEach { f ->
            val ext = f.extension.lowercase()
            val tipo = tipos.entries.firstOrNull { ext in it.value }?.key ?: "Otros"
            movs += f to File(File(dl, tipo), f.name)
            conteo[tipo] = (conteo[tipo] ?: 0) + 1
        }
        val resumen = if (movs.isEmpty()) "Tu carpeta de descargas ya está ordenada."
        else "Voy a ordenar ${movs.size} descargas en carpetas: " +
            conteo.entries.joinToString(", ") { "${it.key} (${it.value})" } + "."
        return Plan(movs, resumen)
    }

    // ---------- Repetidos ----------
    fun planRepetidos(): Plan {
        val carpetas = listOf("DCIM", "Pictures", "Download", "Documents", "Movies", "Music").map { File(raiz, it) }
        val porTamano = HashMap<Long, MutableList<File>>()
        for (c in carpetas) {
            c.walkTopDown().onEnter { !ignorar(it) && !it.absolutePath.contains("/Oraculo/Papelera") }
                .filter { it.isFile && it.length() > 0 }
                .forEach { porTamano.getOrPut(it.length()) { mutableListOf() }.add(it) }
        }
        val papelera = File(raiz, "Oraculo/Papelera")
        val movs = mutableListOf<Pair<File, File>>()
        var espacio = 0L
        for (grupo in porTamano.values) {
            if (grupo.size < 2 || grupo[0].length() > 300L * 1024 * 1024) continue
            val porHuella = grupo.groupBy { huella(it) }
            for ((h, iguales) in porHuella) {
                if (h == null || iguales.size < 2) continue
                val ordenados = iguales.sortedBy { it.lastModified() }
                for (copia in ordenados.drop(1)) {
                    movs += copia to File(papelera, copia.name)
                    espacio += copia.length()
                }
            }
        }
        val resumen = if (movs.isEmpty()) "No encontré archivos repetidos."
        else "Encontré ${movs.size} archivos repetidos que ocupan ${Texto.tamano(espacio)}. " +
            "Los moveré a la carpeta Oraculo/Papelera para que los revises y borres tú."
        return Plan(movs, resumen)
    }

    private fun huella(f: File): String? = try {
        val md = MessageDigest.getInstance("MD5")
        f.inputStream().use { entrada ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = entrada.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) { null }

    // ---------- Lo que más ocupa ----------
    fun masGrandes(): String {
        val archivos = raiz.walkTopDown().onEnter { !ignorar(it) }
            .filter { it.isFile }
            .sortedByDescending { it.length() }
            .take(5)
            .toList()
        if (archivos.isEmpty()) return "No encontré archivos."
        return "Lo que más ocupa: " + archivos.joinToString("; ") { "${it.name}, ${Texto.tamano(it.length())}" } + "."
    }

    // ---------- Ejecutar un plan ----------
    fun ejecutar(plan: Plan): String {
        var ok = 0
        val rutas = mutableListOf<String>()
        for ((de, a0) in plan.movimientos) {
            val carpeta = a0.parentFile ?: continue
            carpeta.mkdirs()
            val destino = destinoLibre(carpeta, a0.name)
            if (de.renameTo(destino)) {
                ok++
                rutas += de.absolutePath
                rutas += destino.absolutePath
            }
        }
        if (rutas.isNotEmpty()) MediaScannerConnection.scanFile(a, rutas.toTypedArray(), null, null)
        val fallos = plan.movimientos.size - ok
        return "Listo, moví $ok archivos." + if (fallos > 0) " $fallos no se pudieron mover." else ""
    }
}
