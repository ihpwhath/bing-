package com.example.data

import android.content.Context
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

object HttpClientProvider {

    private const val HTTP_CACHE_SIZE_BYTES = 2L * 1024L * 1024L // 2 MB conditional GET cache

    @Volatile
    private var cacheDirectory: File? = null

    /**
     * Records the HTTP cache directory without touching the filesystem on the main thread;
     * OkHttp initializes the disk journal lazily on the first background network call.
     */
    fun initCacheDir(context: Context) {
        if (cacheDirectory == null) {
            cacheDirectory = File(context.applicationContext.cacheDir, "http_cache")
        }
    }

    val client: OkHttpClient by lazy {
        val builder = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)

        cacheDirectory?.let { dir ->
            builder.cache(Cache(dir, HTTP_CACHE_SIZE_BYTES))
        }
        builder.build()
    }
}
