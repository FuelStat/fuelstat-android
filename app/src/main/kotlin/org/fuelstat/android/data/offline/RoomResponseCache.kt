package org.fuelstat.android.data.offline

import org.fuelstat.core.api.CachedResponse
import org.fuelstat.core.api.ResponseCache

/** Stores answers of one [account] (see [org.fuelstat.core.sync.accountKey]). */
class RoomResponseCache(
    private val dao: CacheDao,
    private val account: String,
    private val maxRows: Int = MAX_ROWS,
    private val now: () -> Long = System::currentTimeMillis,
) : ResponseCache {
    override suspend fun read(key: String): CachedResponse? =
        dao.find(account, key)?.let { CachedResponse(it.body, it.storedAt) }

    override suspend fun write(key: String, body: String) {
        // An older answer must not stay either, or it would come back as if it were the last one.
        if (body.length > MAX_BODY) dao.delete(account, key) else dao.put(CachedResponseRow(account, key, body, now()), maxRows)
    }

    private companion object {
        const val MAX_ROWS = 300

        /** SQLite cursors on Android cannot read rows above 2 MB (UTF-8 bytes, up to 3 per character). */
        const val MAX_BODY = 500_000
    }
}
