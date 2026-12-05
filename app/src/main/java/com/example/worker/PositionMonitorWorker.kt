package com.example.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.PositionLifecycleManager
import kotlinx.coroutines.CancellationException

private const val TAG = "PositionMonitorWorker"

/**
 * Worker periódico (cada 15 min) que vigila las posiciones abiertas:
 * cierra al tocar SL/TP, aplica break-even y recolecta órdenes huérfanas.
 */
class PositionMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val manager = PositionLifecycleManager(applicationContext)
        return try {
            manager.reapStuckOrders()
            val events = manager.monitorOpenPositions()
            if (events.isNotEmpty()) Log.i(TAG, "Eventos de posición: ${events.joinToString()}")
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallo monitoreando posiciones", e)
            Result.retry()
        }
    }
}

/** Re-encola las órdenes programadas cuando el dispositivo arranca. */
class OrderRebootWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        PositionLifecycleManager(applicationContext).rearmPendingOrders()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Fallo re-armando órdenes tras reinicio", e)
        Result.retry()
    }
}
