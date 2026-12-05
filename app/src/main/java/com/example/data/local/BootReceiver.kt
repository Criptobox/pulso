package com.example.data.local

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import com.example.worker.OrderRebootWorker

/**
 * Tras reiniciar el móvil, WorkManager conserva la cola, pero si el proceso murió antes
 * del `enqueue` o el usuario restauró la app, las órdenes quedaban "programadas" para
 * siempre. Este receptor vuelve a encolarlas al arrancar el dispositivo.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val request = OneTimeWorkRequestBuilder<OrderRebootWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        runCatching {
            androidx.work.WorkManager.getInstance(context.applicationContext).enqueue(request)
        }
    }
}
