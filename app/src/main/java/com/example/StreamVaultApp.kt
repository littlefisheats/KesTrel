package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.local.SettingsRepository
import com.example.data.repository.DownloadRepository
import com.example.download.DownloadEngine
import com.example.engine.AdBlockInterceptor
import com.example.engine.AdBlockerEngine
import com.example.engine.VideoSnifferEngine
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class StreamVaultApp : Application() {

    lateinit var okHttpClient: OkHttpClient
        private set

    lateinit var webViewOkHttpClient: OkHttpClient
        private set

    lateinit var database: AppDatabase
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var downloadRepository: DownloadRepository
        private set

    lateinit var adBlockerEngine: AdBlockerEngine
        private set

    lateinit var adBlockInterceptor: AdBlockInterceptor
        private set

    lateinit var videoSnifferEngine: VideoSnifferEngine
        private set

    lateinit var downloadEngine: DownloadEngine
        private set

    override fun onCreate() {
        super.onCreate()
        adBlockerEngine = AdBlockerEngine()
        adBlockInterceptor = AdBlockInterceptor(adBlockerEngine)

        // Base client used by VideoSnifferEngine and DownloadEngine so disguised cross-origin
        // media segments are never mistakenly blocked by WebView script-filtering rules.
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        // WebView session client shares the exact same ConnectionPool & Dispatcher via newBuilder()
        // while enforcing AdBlockInterceptor on intercepted browser requests.
        webViewOkHttpClient = okHttpClient.newBuilder()
            .addInterceptor(adBlockInterceptor)
            .build()

        database = AppDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        downloadRepository = DownloadRepository(
            downloadDao = database.downloadDao(),
            bookmarkDao = database.bookmarkDao(),
            historyDao = database.historyDao()
        )
        videoSnifferEngine = VideoSnifferEngine(okHttpClient, adBlockerEngine)
        downloadEngine = DownloadEngine(
            context = this,
            okHttpClient = okHttpClient,
            repository = downloadRepository,
            snifferEngine = videoSnifferEngine
        )
    }
}
