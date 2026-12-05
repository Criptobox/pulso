package com.example.data.local

import android.content.Context
import com.example.domain.model.Candle
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection

/**
 * Caché local del escáner para poder abrir la app sin red.
 * Guarda solo los campos que la UI necesita (las velas no se cachean: pesan mucho).
 */
class MarketCacheStore(context: Context) {

    private val dao = AppDatabase.getInstance(context.applicationContext).marketCacheDao()

    companion object {
        /** Los datos cacheados más viejos que esto se marcan como "desactualizados" en la UI. */
        const val STALE_AFTER_MILLIS = 15 * 60 * 1000L
        private const val SEPARATOR = "\u001F"
    }

    suspend fun save(snapshots: List<TechnicalSnapshot>, nowMillis: Long = System.currentTimeMillis()) {
        if (snapshots.isEmpty()) return
        dao.upsertAll(
            snapshots.map { snap ->
                MarketCacheEntity(
                    symbol = snap.symbol,
                    companyName = snap.companyName,
                    currentPrice = snap.currentPrice,
                    dailyChangePct = snap.dailyChangePct,
                    rsi14 = snap.rsi14,
                    ema9 = snap.ema9,
                    ema21 = snap.ema21,
                    ema50 = snap.ema50,
                    macdHistogram = snap.macdHistogram,
                    atrPct = snap.atrPct,
                    bollingerUpper = snap.bollingerUpper,
                    bollingerLower = snap.bollingerLower,
                    volumeRatio = snap.volumeRatio,
                    setupScore = snap.setupScore,
                    directionName = snap.recommendedDirection.name,
                    signalStrengthLabel = snap.signalStrengthLabel,
                    rationaleJson = snap.rationaleBullets.joinToString(SEPARATOR) { it.replace(SEPARATOR, " ") },
                    slAtrSafe = snap.slAtrSafe,
                    cachedAtMillis = nowMillis
                )
            }
        )
    }

    suspend fun load(): List<TechnicalSnapshot> = dao.getAll().map { it.toSnapshot() }

    suspend fun lastCachedAt(): Long? = dao.lastCachedAt()

    suspend fun isStale(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val last = dao.lastCachedAt() ?: return true
        return nowMillis - last > STALE_AFTER_MILLIS
    }

    suspend fun clear() = dao.clear()

    private fun MarketCacheEntity.toSnapshot(): TechnicalSnapshot = TechnicalSnapshot(
        symbol = symbol,
        companyName = companyName,
        currentPrice = currentPrice,
        dailyChangePct = dailyChangePct,
        candles = emptyList<Candle>(),
        rsi14 = rsi14,
        ema9 = ema9,
        ema21 = ema21,
        ema50 = ema50,
        macdLine = 0.0,
        macdSignal = 0.0,
        macdHistogram = macdHistogram,
        atr14 = currentPrice * (atrPct / 100.0),
        atrPct = atrPct,
        bollingerUpper = bollingerUpper,
        bollingerLower = bollingerLower,
        volumeRatio = volumeRatio,
        setupScore = setupScore,
        recommendedDirection = runCatching { TradeDirection.valueOf(directionName) }
            .getOrDefault(TradeDirection.LONG),
        signalStrengthLabel = signalStrengthLabel,
        rationaleBullets = rationaleJson.split(SEPARATOR).filter { it.isNotBlank() },
        slAtrSafe = slAtrSafe,
        fetchedAtMillis = cachedAtMillis
    )
}
