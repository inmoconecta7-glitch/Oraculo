package com.oraculo.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Servicio de accesibilidad: permite a Oráculo tocar botones por ti
 * (por ejemplo "Enviar" en WhatsApp) y hacer acciones globales.
 * Solo actúa cuando tú se lo pides.
 */
class OraculoAccesibilidad : AccessibilityService() {

    companion object {
        @Volatile var instancia: OraculoAccesibilidad? = null
        @Volatile var envioPendienteHasta = 0L
        fun activo() = instancia != null
    }

    override fun onServiceConnected() { instancia = this }

    override fun onDestroy() {
        instancia = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(evento: AccessibilityEvent?) {
        if (evento == null || System.currentTimeMillis() > envioPendienteHasta) return
        val pkg = evento.packageName?.toString() ?: return
        if (!pkg.startsWith("com.whatsapp")) return
        val raiz = rootInActiveWindow ?: return
        val porId = listOf("$pkg:id/send", "$pkg:id/send_container")
            .flatMap { raiz.findAccessibilityNodeInfosByViewId(it).orEmpty() }
            .firstOrNull { it.isVisibleToUser }
        val boton = porId ?: buscarPorDescripcion(raiz, setOf("enviar", "send"))
        if (boton != null && tocar(boton)) envioPendienteHasta = 0L
    }

    private fun buscarPorDescripcion(nodo: AccessibilityNodeInfo, textos: Set<String>): AccessibilityNodeInfo? {
        val d = nodo.contentDescription?.toString()?.lowercase()
        if (d != null && d in textos && nodo.isVisibleToUser) return nodo
        for (i in 0 until nodo.childCount) {
            val hijo = nodo.getChild(i) ?: continue
            buscarPorDescripcion(hijo, textos)?.let { return it }
        }
        return null
    }

    private fun tocar(nodo: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = nodo
        while (n != null && !n.isClickable) n = n.parent
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /** Toca el primer elemento visible con ese texto en la pantalla actual. */
    fun tocarTexto(texto: String): Boolean {
        val raiz = rootInActiveWindow ?: return false
        val nodo = raiz.findAccessibilityNodeInfosByText(texto).orEmpty().firstOrNull { it.isVisibleToUser }
            ?: return false
        return tocar(nodo)
    }

    fun accion(global: Int): Boolean = performGlobalAction(global)
}
