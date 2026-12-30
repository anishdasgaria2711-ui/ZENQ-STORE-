package com.example.data

import android.content.Context
import com.example.data.ai.ZenqAiRepository
import com.example.data.download.DownloadEngine
import com.example.data.local.ZenqDatabase
import com.example.data.local.ZenqPreferences
import com.example.data.network.CatalogueRepository
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.platform.AppInstaller
import com.example.platform.InstalledAppsManager
import com.example.platform.PrivilegedToolsDetector
import com.example.platform.SentinelScanner

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: ZenqDatabase by lazy { ZenqDatabase.getInstance(appContext) }
    val preferences: ZenqPreferences by lazy { ZenqPreferences(appContext) }
    val networkClient: NetworkClient by lazy { NetworkClient(appContext) }
    val catalogueRepository: CatalogueRepository by lazy {
        CatalogueRepository(networkClient, database.cachedAppDao())
    }
    val forgeResolver: ForgeReleaseResolver by lazy { ForgeReleaseResolver(networkClient) }
    val appInstaller: AppInstaller by lazy { AppInstaller(appContext) }
    val installedAppsManager: InstalledAppsManager by lazy { InstalledAppsManager(appContext) }
    val privilegedToolsDetector: PrivilegedToolsDetector by lazy { PrivilegedToolsDetector(appContext) }
    val sentinelScanner: SentinelScanner by lazy {
        SentinelScanner(appContext, networkClient, database.scanResultDao())
    }
    val aiRepository: ZenqAiRepository by lazy { ZenqAiRepository() }

    @Volatile
    var onDownloadCompleteCallback: (suspend () -> Unit)? = null

    val downloadEngine: DownloadEngine by lazy {
        DownloadEngine(
            context = appContext,
            networkClient = networkClient,
            downloadDao = database.downloadDao(),
            onDownloadCompleted = { onDownloadCompleteCallback?.invoke() },
        )
    }
}
