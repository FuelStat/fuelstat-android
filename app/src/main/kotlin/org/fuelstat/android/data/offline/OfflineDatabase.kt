package org.fuelstat.android.data.offline

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** An answer of the API as it was received. Can be thrown away at any time. */
@Entity(tableName = "cached_responses", primaryKeys = ["account", "key"], indices = [Index("stored_at")])
data class CachedResponseRow(
    val account: String,
    val key: String,
    val body: String,
    @ColumnInfo(name = "stored_at") val storedAt: Long,
)

/** An entry the server does not have yet. The only copy of what the user typed, so it is never dropped silently. */
@Entity(tableName = "outbox", indices = [Index("id", unique = true), Index("account")])
data class OutboxRow(
    /** Order of capture. */
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val id: String,
    val account: String,
    val kind: String,
    @ColumnInfo(name = "vehicle_id") val vehicleId: String,
    val body: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val status: String,
    val attempts: Int,
    @ColumnInfo(name = "not_before") val notBefore: Long,
    @ColumnInfo(name = "error_status") val errorStatus: Int?,
    @ColumnInfo(name = "error_code") val errorCode: String?,
    @ColumnInfo(name = "error_message") val errorMessage: String?,
)

@Dao
interface CacheDao {
    @Query("SELECT * FROM cached_responses WHERE account = :account AND `key` = :key")
    suspend fun find(account: String, key: String): CachedResponseRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: CachedResponseRow)

    @Query("DELETE FROM cached_responses WHERE account = :account AND `key` = :key")
    suspend fun delete(account: String, key: String)

    @Query(
        "DELETE FROM cached_responses WHERE rowid NOT IN " +
            "(SELECT rowid FROM cached_responses ORDER BY stored_at DESC, rowid DESC LIMIT :rows)",
    )
    suspend fun trim(rows: Int)

    @Transaction
    suspend fun put(row: CachedResponseRow, maxRows: Int) {
        insert(row)
        trim(maxRows)
    }

    @Query("DELETE FROM cached_responses")
    suspend fun clear()

    /** Answers of an account that was signed in before, e.g. written while it was signed out. */
    @Query("DELETE FROM cached_responses WHERE account != :account")
    suspend fun clearOthers(account: String)

    @Query("SELECT COUNT(*) FROM cached_responses")
    suspend fun count(): Int
}

@Dao
interface OutboxDao {
    @Query("SELECT * FROM outbox WHERE account = :account ORDER BY seq")
    fun watch(account: String): Flow<List<OutboxRow>>

    @Query("SELECT COUNT(*) FROM outbox WHERE account = :account")
    suspend fun count(account: String): Int

    @Query("SELECT * FROM outbox WHERE account = :account AND status = :status ORDER BY seq")
    suspend fun withStatus(account: String, status: String): List<OutboxRow>

    @Query("SELECT * FROM outbox WHERE account = :account AND status = :status ORDER BY seq LIMIT 1")
    suspend fun first(account: String, status: String): OutboxRow?

    @Query("SELECT * FROM outbox WHERE id = :id")
    suspend fun find(id: String): OutboxRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: OutboxRow)

    @Query(
        "UPDATE outbox SET status = :status, attempts = :attempts, not_before = :notBefore, error_status = :errorStatus, " +
            "error_code = :errorCode, error_message = :errorMessage WHERE id = :id",
    )
    suspend fun update(
        id: String,
        status: String,
        attempts: Int,
        notBefore: Long,
        errorStatus: Int?,
        errorCode: String?,
        errorMessage: String?,
    )

    @Query("UPDATE outbox SET status = :to WHERE account = :account AND status = :from")
    suspend fun changeStatus(account: String, from: String, to: String)

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun delete(id: String)

    /** Discarding is not possible while the entry is on its way: it would be on the server and gone here. */
    @Query("DELETE FROM outbox WHERE id = :id AND status != :sending")
    suspend fun discard(id: String, sending: String)

    @Query("DELETE FROM outbox WHERE account = :account")
    suspend fun clear(account: String)
}

/**
 * Data kept on the device: a cache for reading and the outbox. Private to the app and excluded from backups (see
 * AndroidManifest.xml). Every change of a table needs a new version with a migration, because the outbox holds entries
 * that exist nowhere else; the schemas are in `app/schemas`.
 */
@Database(entities = [CachedResponseRow::class, OutboxRow::class], version = 1)
abstract class OfflineDatabase : RoomDatabase() {
    abstract fun cache(): CacheDao
    abstract fun outbox(): OutboxDao

    companion object {
        fun open(context: Context): OfflineDatabase =
            Room.databaseBuilder(context.applicationContext, OfflineDatabase::class.java, "offline.db").build()
    }
}
