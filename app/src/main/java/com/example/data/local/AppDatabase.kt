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
    entities = [ScheduledOrderEntity::class, WatchlistTickerEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scheduledOrderDao(): ScheduledOrderDao
    abstract fun watchlistDao(): WatchlistDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pulso_lab.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
