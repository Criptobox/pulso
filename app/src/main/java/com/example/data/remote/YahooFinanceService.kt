package com.example.data.remote

import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface YahooFinanceService {
    @GET("v8/finance/chart/{symbol}")
    suspend fun getChart(
        @Path("symbol") symbol: String,
        @Query("range") range: String = "3mo",
        @Query("interval") interval: String = "1d"
    ): YahooChartResponse
}

@JsonClass(generateAdapter = true)
data class YahooChartResponse(
    val chart: YahooChartBody?
)

@JsonClass(generateAdapter = true)
data class YahooChartBody(
    val result: List<YahooChartResult>?,
    val error: YahooChartError?
)

@JsonClass(generateAdapter = true)
data class YahooChartError(
    val code: String?,
    val description: String?
)

@JsonClass(generateAdapter = true)
data class YahooChartResult(
    val meta: YahooChartMeta?,
    val timestamp: List<Long>?,
    val indicators: YahooChartIndicators?
)

@JsonClass(generateAdapter = true)
data class YahooChartMeta(
    val symbol: String?,
    val shortName: String?,
    val longName: String?,
    val regularMarketPrice: Double?
)

@JsonClass(generateAdapter = true)
data class YahooChartIndicators(
    val quote: List<YahooQuoteSeries>?
)

@JsonClass(generateAdapter = true)
data class YahooQuoteSeries(
    val open: List<Double?>?,
    val high: List<Double?>?,
    val low: List<Double?>?,
    val close: List<Double?>?,
    val volume: List<Long?>?
)
