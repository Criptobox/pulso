package com.example.data.remote

import android.util.Log
import com.example.domain.indicators.TechnicalIndicators
import com.example.domain.model.Candle
import com.example.domain.model.TechnicalSnapshot
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

private const val TAG = "MarketDataRepository"

class MarketDataRepository {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", "Mozilla/5.0 (Android 15; Mobile) PulsoLab/1.0")
                .header("Accept", "application/json")
                .build()
            chain.proceed(req)
        })
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    private val yahooService: YahooFinanceService = Retrofit.Builder()
        .baseUrl("https://query1.finance.yahoo.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(YahooFinanceService::class.java)

    companion object {
        val DEFAULT_UNIVERSE = listOf(
            "NVDA" to "NVIDIA Corp.",
            "AAPL" to "Apple Inc.",
            "MSFT" to "Microsoft Corp.",
            "TSLA" to "Tesla Inc.",
            "AMD" to "Advanced Micro Devices",
            "META" to "Meta Platforms",
            "AMZN" to "Amazon.com Inc.",
            "GOOGL" to "Alphabet Inc.",
            "SPY" to "SPDR S&P 500 ETF",
            "QQQ" to "Invesco QQQ Trust"
        )
    }

    suspend fun fetchSymbolSnapshot(
        symbol: String,
        fallbackName: String = symbol
    ): Result<TechnicalSnapshot> = withContext(Dispatchers.IO) {
        val cleanSymbol = symbol.trim().uppercase()
        try {
            val response = yahooService.getChart(cleanSymbol)
            val result = response.chart?.result?.firstOrNull()
                ?: return@withContext Result.failure(
                    IllegalStateException(
                        response.chart?.error?.description ?: "Sin datos de mercado para $cleanSymbol"
                    )
                )

            val timestamps = result.timestamp.orEmpty()
            val quote = result.indicators?.quote?.firstOrNull()
                ?: return@withContext Result.failure(IllegalStateException("Serie OHLCV vacía para $cleanSymbol"))

            val opens = quote.open.orEmpty()
            val highs = quote.high.orEmpty()
            val lows = quote.low.orEmpty()
            val closes = quote.close.orEmpty()
            val volumes = quote.volume.orEmpty()

            val candles = mutableListOf<Candle>()
            for (i in timestamps.indices) {
                val c = closes.getOrNull(i) ?: continue
                val o = opens.getOrNull(i) ?: c
                val h = highs.getOrNull(i) ?: c
                val l = lows.getOrNull(i) ?: c
                val v = volumes.getOrNull(i) ?: 0L
                candles.add(
                    Candle(
                        timestampSec = timestamps[i],
                        open = o,
                        high = h,
                        low = l,
                        close = c,
                        volume = v
                    )
                )
            }

            if (candles.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Sin velas válidas para $cleanSymbol"))
            }

            val resolvedName = result.meta?.shortName
                ?: result.meta?.longName
                ?: fallbackName

            val snapshot = TechnicalIndicators.analyzeStock(
                symbol = cleanSymbol,
                companyName = resolvedName,
                candles = candles
            )
            Result.success(snapshot)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching market data for $cleanSymbol", e)
            Result.failure(e)
        }
    }

    suspend fun scanUniverse(
        symbols: List<Pair<String, String>> = DEFAULT_UNIVERSE
    ): Result<List<TechnicalSnapshot>> = coroutineScope {
        try {
            val results = symbols.map { (sym, name) ->
                async { fetchSymbolSnapshot(sym, name) }
            }.awaitAll()

            val successful = results.mapNotNull { it.getOrNull() }
                .sortedByDescending { it.setupScore }

            if (successful.isEmpty()) {
                val firstError = results.firstOrNull { it.isFailure }?.exceptionOrNull()
                Result.failure(firstError ?: IllegalStateException("No se pudieron cargar cotizaciones reales."))
            } else {
                Result.success(successful)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
