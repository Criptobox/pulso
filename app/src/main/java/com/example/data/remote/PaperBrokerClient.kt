package com.example.data.remote

import com.example.data.security.PaperApiCredentials
import com.example.data.security.SecureKeyVault
import com.example.domain.model.OrderType
import com.example.domain.model.TradeDirection
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

interface PaperBrokerApiService {
    @GET("v2/account")
    suspend fun getAccount(
        @Header("APCA-API-KEY-ID") apiKeyId: String,
        @Header("APCA-API-SECRET-KEY") apiSecret: String
    ): Response<AlpacaAccountDto>

    @POST("v2/orders")
    suspend fun submitOrder(
        @Header("APCA-API-KEY-ID") apiKeyId: String,
        @Header("APCA-API-SECRET-KEY") apiSecret: String,
        @Body request: AlpacaBracketOrderRequest
    ): Response<AlpacaOrderDto>
}

@JsonClass(generateAdapter = true)
data class AlpacaAccountDto(
    val id: String?,
    val status: String?,
    val equity: String?,
    @Json(name = "buying_power") val buyingPower: String?
)

@JsonClass(generateAdapter = true)
data class AlpacaBracketOrderRequest(
    val symbol: String,
    val qty: String,
    val side: String,
    val type: String,
    @Json(name = "time_in_force") val timeInForce: String = "gtc",
    // Idempotencia: si el Worker reintenta, el bróker rechaza el duplicado.
    @Json(name = "client_order_id") val clientOrderId: String? = null,
    @Json(name = "order_class") val orderClass: String = "bracket",
    @Json(name = "limit_price") val limitPrice: String? = null,
    @Json(name = "take_profit") val takeProfit: AlpacaTakeProfitSpec,
    @Json(name = "stop_loss") val stopLoss: AlpacaStopLossSpec
)

@JsonClass(generateAdapter = true)
data class AlpacaTakeProfitSpec(
    @Json(name = "limit_price") val limitPrice: String
)

@JsonClass(generateAdapter = true)
data class AlpacaStopLossSpec(
    @Json(name = "stop_price") val stopPrice: String
)

@JsonClass(generateAdapter = true)
data class AlpacaOrderDto(
    val id: String?,
    val symbol: String?,
    val status: String?,
    @Json(name = "filled_avg_price") val filledAvgPrice: String?
)

class PaperBrokerClient {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    // No HTTP body/header logging to prevent credential leakage in logcat
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun buildService(baseUrl: String): PaperBrokerApiService {
        val validUrl = SecureKeyVault.validateBrokerUrl(baseUrl).getOrThrow()
        return Retrofit.Builder()
            .baseUrl(validUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(PaperBrokerApiService::class.java)
    }

    suspend fun testConnection(credentials: PaperApiCredentials): Result<AlpacaAccountDto> =
        withContext(Dispatchers.IO) {
            try {
                val service = buildService(credentials.baseUrl)
                val response = service.getAccount(credentials.apiKeyId, credentials.apiSecret)
                if (response.isSuccessful && response.body() != null) {
                    Result.success(response.body()!!)
                } else {
                    Result.failure(
                        IllegalStateException("HTTP ${response.code()}: Error al verificar la cuenta Paper.")
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun submitBracketPaperOrder(
        credentials: PaperApiCredentials,
        clientOrderId: String? = null,
        symbol: String,
        shares: Double,
        direction: TradeDirection,
        orderType: OrderType,
        limitPrice: Double?,
        takeProfitPrice: Double,
        stopLossPrice: Double
    ): Result<AlpacaOrderDto> = withContext(Dispatchers.IO) {
        try {
            val service = buildService(credentials.baseUrl)
            // Bracket orders on Alpaca Paper require integer qty
            val integerQty = shares.toInt().coerceAtLeast(1).toString()
            val payload = AlpacaBracketOrderRequest(
                clientOrderId = clientOrderId,
                symbol = symbol.uppercase(),
                qty = integerQty,
                side = direction.apiSide,
                type = orderType.apiType,
                limitPrice = if (orderType == OrderType.LIMIT && limitPrice != null) {
                    String.format(java.util.Locale.US, "%.2f", limitPrice)
                } else null,
                takeProfit = AlpacaTakeProfitSpec(
                    limitPrice = String.format(java.util.Locale.US, "%.2f", takeProfitPrice)
                ),
                stopLoss = AlpacaStopLossSpec(
                    stopPrice = String.format(java.util.Locale.US, "%.2f", stopLossPrice)
                )
            )
            val response = service.submitOrder(credentials.apiKeyId, credentials.apiSecret, payload)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                val errBody = response.errorBody()?.string()?.take(180).orEmpty()
                Result.failure(IllegalStateException("HTTP ${response.code()}: $errBody"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
