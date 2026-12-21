package com.qrlink.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Accesos rápidos de la pantalla de inicio. Cada botón abre OID con un [EXTRA] que dice qué hacer (ver MainActivity.ejecutarAtajo). */
object Atajos {
    const val EXTRA = "atajo"

    fun pendiente(c: Context, atajo: String, codigo: Int): PendingIntent {
        val i = Intent(c, MainActivity::class.java).putExtra(EXTRA, atajo)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(c, codigo, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

/** Widget 4×1: Enviar, Recibir, Ofrecer y Escanear. */
class WidgetAccesos : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val v = RemoteViews(c.packageName, R.layout.widget_accesos)
        v.setOnClickPendingIntent(R.id.wa_enviar, Atajos.pendiente(c, "enviar", 11))
        v.setOnClickPendingIntent(R.id.wa_recibir, Atajos.pendiente(c, "recibir", 12))
        v.setOnClickPendingIntent(R.id.wa_ofrecer, Atajos.pendiente(c, "ofrecer", 13))
        v.setOnClickPendingIntent(R.id.wa_escanear, Atajos.pendiente(c, "escanear", 14))
        ids.forEach { m.updateAppWidget(it, v) }
    }
}

/** Widget 2×1: «Pegar y enviar» (usa lo último que copiaste) y Escanear. */
class WidgetRapido : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val v = RemoteViews(c.packageName, R.layout.widget_rapido)
        v.setOnClickPendingIntent(R.id.wr_pegar, Atajos.pendiente(c, "pegar", 21))
        v.setOnClickPendingIntent(R.id.wr_escanear, Atajos.pendiente(c, "escanear", 22))
        ids.forEach { m.updateAppWidget(it, v) }
    }
}
