package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.domain.model.TradeDirection
import com.example.domain.model.TradeJournalEntry
import com.example.domain.model.TradeOutcome
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scheduled_orders")
data class ScheduledOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val directionName: String,
    val orderTypeName: String,
    val shares: Double,
    val entryPriceEstimate: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    val capitalRiskPct: Double,
    val stopLossPct: Double,
    val takeProfitPct: Double,
    val scheduledAtMillis: Long,
    val executionMode: String,
    val statusName: String,
    val executedPrice: Double? = null,
    val externalOrderId: String? = null,
    val statusMessage: String = "",
    val workRequestId: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val executedAtMillis: Long? = null
)

@Entity(tableName = "watchlist_tickers")
data class WatchlistTickerEntity(
    @PrimaryKey val symbol: String,
    val displayName: String,
    val addedAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface ScheduledOrderDao {
    @Query("SELECT * FROM scheduled_orders ORDER BY scheduledAtMillis DESC")
    fun observeAllOrders(): Flow<List<ScheduledOrderEntity>>

    @Query("SELECT * FROM scheduled_orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderById(orderId: Long): ScheduledOrderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrder(order: ScheduledOrderEntity): Long

    @Query(
        "UPDATE scheduled_orders SET statusName = :statusName, executedPrice = :executedPrice, " +
            "stopLossPrice = :stopLossPrice, takeProfitPrice = :takeProfitPrice, " +
            "externalOrderId = :externalOrderId, statusMessage = :statusMessage, " +
            "executedAtMillis = :executedAtMillis WHERE id = :orderId"
    )
    suspend fun updateExecutionResult(
        orderId: Long,
        statusName: String,
        executedPrice: Double?,
        stopLossPrice: Double,
        takeProfitPrice: Double,
        externalOrderId: String?,
        statusMessage: String,
        executedAtMillis: Long?
    )

    @Query("UPDATE scheduled_orders SET workRequestId = :workId WHERE id = :orderId")
    suspend fun updateWorkRequestId(orderId: Long, workId: String)

    @Query("UPDATE scheduled_orders SET statusName = :statusName, statusMessage = :message WHERE id = :orderId")
    suspend fun updateStatus(orderId: Long, statusName: String, message: String)

    @Query("DELETE FROM scheduled_orders WHERE id = :orderId")
    suspend fun deleteOrderById(orderId: Long)

    @Query("SELECT * FROM scheduled_orders WHERE statusName = :statusName ORDER BY scheduledAtMillis ASC")
    suspend fun getOrdersByStatus(statusName: String): List<ScheduledOrderEntity>

    @Query("SELECT * FROM scheduled_orders WHERE statusName = :statusName AND executedAtMillis >= :sinceMillis")
    suspend fun getOrdersByStatusSince(statusName: String, sinceMillis: Long): List<ScheduledOrderEntity>

    @Query(
        "UPDATE scheduled_orders SET statusName = :statusName, executedPrice = :exitPrice, " +
            "statusMessage = :message, executedAtMillis = :executedAtMillis WHERE id = :orderId"
    )
    suspend fun closePosition(
        orderId: Long,
        statusName: String,
        exitPrice: Double,
        message: String,
        executedAtMillis: Long
    )
}

/** Una operación cerrada del journal. */
@Entity(tableName = "trade_journal")
data class TradeJournalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orderId: Long,
    val symbol: String,
    val directionName: String,
    val entryPrice: Double,
    val exitPrice: Double,
    val shares: Double,
    val realizedPnlUsd: Double,
    val realizedPnlPct: Double,
    val outcomeName: String,
    val reason: String,
    val closedAtMillis: Long
) {
    fun toDomain(): TradeJournalEntry = TradeJournalEntry(
        id = id,
        orderId = orderId,
        symbol = symbol,
        direction = runCatching { TradeDirection.valueOf(directionName) }.getOrDefault(TradeDirection.LONG),
        entryPrice = entryPrice,
        exitPrice = exitPrice,
        shares = shares,
        realizedPnlUsd = realizedPnlUsd,
        realizedPnlPct = realizedPnlPct,
        outcome = runCatching { TradeOutcome.valueOf(outcomeName) }.getOrDefault(TradeOutcome.UNKNOWN),
        closedAtMillis = closedAtMillis,
        reason = reason
    )
}

@Dao
interface TradeJournalDao {
    @Query("SELECT * FROM trade_journal ORDER BY closedAtMillis ASC")
    fun observeEntries(): Flow<List<TradeJournalEntity>>

    @Query("SELECT * FROM trade_journal WHERE closedAtMillis >= :sinceMillis ORDER BY closedAtMillis ASC")
    suspend fun getEntriesSince(sinceMillis: Long): List<TradeJournalEntity>

    @Query("SELECT * FROM trade_journal ORDER BY closedAtMillis ASC")
    suspend fun getAllEntries(): List<TradeJournalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: TradeJournalEntity): Long
}

/** Últimas cotizaciones para poder operar el escáner sin red. */
@Entity(tableName = "market_cache")
data class MarketCacheEntity(
    @PrimaryKey val symbol: String,
    val companyName: String,
    val currentPrice: Double,
    val dailyChangePct: Double,
    val rsi14: Double,
    val ema9: Double,
    val ema21: Double,
    val ema50: Double,
    val macdHistogram: Double,
    val atrPct: Double,
    val bollingerUpper: Double,
    val bollingerLower: Double,
    val volumeRatio: Double,
    val setupScore: Int,
    val directionName: String,
    val signalStrengthLabel: String,
    val rationaleJson: String,
    val slAtrSafe: Boolean,
    val cachedAtMillis: Long
)

@Dao
interface MarketCacheDao {
    @Query("SELECT * FROM market_cache ORDER BY setupScore DESC")
    suspend fun getAll(): List<MarketCacheEntity>

    @Query("SELECT MAX(cachedAtMillis) FROM market_cache")
    suspend fun lastCachedAt(): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<MarketCacheEntity>)

    @Query("DELETE FROM market_cache")
    suspend fun clear()
}

@Dao
interface WatchlistDao {
    @Query("SELECT * FROM watchlist_tickers ORDER BY addedAtMillis ASC")
    fun observeTickers(): Flow<List<WatchlistTickerEntity>>

    @Query("SELECT * FROM watchlist_tickers ORDER BY addedAtMillis ASC")
    suspend fun getTickersOnce(): List<WatchlistTickerEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTicker(ticker: WatchlistTickerEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(tickers: List<WatchlistTickerEntity>)

    @Query("DELETE FROM watchlist_tickers WHERE symbol = :symbol")
    suspend fun deleteTicker(symbol: String)
}

@Database(
    entities = [
        ScheduledOrderEntity::class,
        WatchlistTickerEntity::class,
        TradeJournalEntity::class,
        MarketCacheEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scheduledOrderDao(): ScheduledOrderDao
    abstract fun watchlistDao(): WatchlistDao
    abstract fun tradeJournalDao(): TradeJournalDao
    abstract fun marketCacheDao(): MarketCacheDao

    companion object {
        /** v1 -> v2: journal de operaciones + caché de mercado offline. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `trade_journal` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`orderId` INTEGER NOT NULL, " +
                        "`symbol` TEXT NOT NULL, " +
                        "`directionName` TEXT NOT NULL, " +
                        "`entryPrice` REAL NOT NULL, " +
                        "`exitPrice` REAL NOT NULL, " +
                        "`shares` REAL NOT NULL, " +
                        "`realizedPnlUsd` REAL NOT NULL, " +
                        "`realizedPnlPct` REAL NOT NULL, " +
                        "`outcomeName` TEXT NOT NULL, " +
                        "`reason` TEXT NOT NULL, " +
                        "`closedAtMillis` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `market_cache` (" +
                        "`symbol` TEXT NOT NULL PRIMARY KEY, " +
                        "`companyName` TEXT NOT NULL, " +
                        "`currentPrice` REAL NOT NULL, " +
                        "`dailyChangePct` REAL NOT NULL, " +
                        "`rsi14` REAL NOT NULL, " +
                        "`ema9` REAL NOT NULL, " +
                        "`ema21` REAL NOT NULL, " +
                        "`ema50` REAL NOT NULL, " +
                        "`macdHistogram` REAL NOT NULL, " +
                        "`atrPct` REAL NOT NULL, " +
                        "`bollingerUpper` REAL NOT NULL, " +
                        "`bollingerLower` REAL NOT NULL, " +
                        "`volumeRatio` REAL NOT NULL, " +
                        "`setupScore` INTEGER NOT NULL, " +
                        "`directionName` TEXT NOT NULL, " +
                        "`signalStrengthLabel` TEXT NOT NULL, " +
                        "`rationaleJson` TEXT NOT NULL, " +
                        "`slAtrSafe` INTEGER NOT NULL, " +
                        "`cachedAtMillis` INTEGER NOT NULL)"
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pulso_lab.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
