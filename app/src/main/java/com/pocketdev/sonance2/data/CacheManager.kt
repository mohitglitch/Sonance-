package com.pocketdev.sonance2.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Stale-while-revalidate caching layer backed by SharedPreferences.
 *
 * Call [init] once (e.g. in Application.onCreate) before using any other method.
 */
object CacheManager {

    private const val PREFS_NAME = "sonance_cache"
    private const val KEY_PREFIX = "cache_"
    private const val TIMESTAMP_PREFIX = "cache_ts_"

    private lateinit var prefs: SharedPreferences
    private val lock = Any()
    private val revalidationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Initialize the cache manager with the application context.
     */
    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Retrieve a cached value or fetch it from the provided [fetcher].
     *
     * Behaviour:
     * - **Fresh cache hit** – returns immediately without calling [fetcher].
     * - **Stale cache hit** – returns the stale value immediately *and* launches a
     *   background coroutine that calls [fetcher] to refresh the cache
     *   (stale-while-revalidate).
     * - **Cache miss** – calls [fetcher] directly, caches the result, and returns it.
     *
     * @param key       Logical cache key (prefixed internally).
     * @param maxAgeMs  Maximum age in milliseconds before a cached entry is considered stale.
     * @param fetcher   Suspend function that produces a fresh value (or null).
     */
    suspend fun getCachedOrFetch(
        key: String,
        maxAgeMs: Long = 5 * 60 * 1000L,
        fetcher: suspend () -> String?
    ): CacheResult = withContext(Dispatchers.IO) {
        val dataKey = "$KEY_PREFIX$key"
        val tsKey = "$TIMESTAMP_PREFIX$key"

        val cachedData: String? = prefs.getString(dataKey, null)
        val cachedTimestamp: Long = prefs.getLong(tsKey, 0L)

        if (cachedData != null) {
            val age = System.currentTimeMillis() - cachedTimestamp
            if (age <= maxAgeMs) {
                // Fresh cache hit
                return@withContext CacheResult(
                    data = cachedData,
                    isFromCache = true,
                    isStale = false
                )
            } else {
                // Stale cache hit – return stale value and revalidate in background
                revalidationScope.launch {
                    val freshData = fetcher()
                    if (freshData != null) {
                        putCache(key, freshData)
                    }
                }
                return@withContext CacheResult(
                    data = cachedData,
                    isFromCache = true,
                    isStale = true
                )
            }
        }

        // Cache miss – fetch synchronously, cache, and return
        val freshData = fetcher()
        if (freshData != null) {
            putCache(key, freshData)
        }
        CacheResult(
            data = freshData,
            isFromCache = false,
            isStale = false
        )
    }

    /**
     * Return the raw cached value for [key], or null if nothing is cached.
     * No staleness check is performed.
     */
    fun getCachedRaw(key: String): String? {
        return prefs.getString("$KEY_PREFIX$key", null)
    }

    /**
     * Store [value] in the cache under [key] together with the current timestamp.
     * Thread-safe via [synchronized].
     */
    fun putCache(key: String, value: String) {
        synchronized(lock) {
            prefs.edit()
                .putString("$KEY_PREFIX$key", value)
                .putLong("$TIMESTAMP_PREFIX$key", System.currentTimeMillis())
                .apply()
        }
    }

    /**
     * Remove all entries from the cache.
     */
    fun clearCache() {
        synchronized(lock) {
            prefs.edit().clear().apply()
        }
    }
}

/**
 * Represents the result of a cache lookup.
 *
 * @property data        The cached or freshly-fetched value (may be null if the fetcher returned null).
 * @property isFromCache Whether the [data] was served from the cache.
 * @property isStale     Whether the cached [data] had exceeded the max age (stale-while-revalidate).
 */
data class CacheResult(
    val data: String?,
    val isFromCache: Boolean,
    val isStale: Boolean
)
