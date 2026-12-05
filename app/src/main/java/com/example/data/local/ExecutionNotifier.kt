package com.example.data.local

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import java.util.Locale
import kotlin.math.abs

/**
 * Notificaciones locales de ejecución/cierre de órdenes.
 * Hoy la app solo mostraba un snackbar si estaba abierta; con esto el usuario se entera
 * aunque la app esté en segundo plano.
 */
object ExecutionNotifier {

    private const val CHANNEL_ID = "pulso_executions"
    private const val CHANNEL_NAME = "Ejecuciones de órdenes"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Avisos de órdenes ejecutadas, Stop-Loss y Take-Profit alcanzados."
            }
        )
    }

    fun notifyExecution(context: Context, symbol: String, price: Double, mode: String) {
        notify(
            context = context,
            title = "$symbol ejecutada ($mode)",
            body = String.format(Locale.US, "Fill de referencia: $%,.2f", price),
            id = symbol.hashCode()
        )
    }

    fun notifyClosed(context: Context, symbol: String, pnlUsd: Double, reason: String) {
        val sign = if (pnlUsd >= 0) "+" else "-"
        notify(
            context = context,
            title = "$symbol cerrada · $sign${String.format(Locale.US, "$%,.2f", abs(pnlUsd))}",
            body = reason,
            id = symbol.hashCode()
        )
    }

    fun notifyBlocked(context: Context, reason: String) {
        notify(context, "Entrada bloqueada por riesgo", reason, id = 9001)
    }

    private fun notify(context: Context, title: String, body: String, id: Int) {
        if (!canPost(context)) return
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    private fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
