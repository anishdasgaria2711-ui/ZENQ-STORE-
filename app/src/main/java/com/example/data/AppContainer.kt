package com.example.data

import android.content.Context
import com.example.data.ai.ZenqAiRepository
import com.example.data.download.DownloadEngine
import com.example.data.local.ZenqDatabase
import com.example.data.local.ZenqPreferences
import com.example.data.network.CatalogueRepository
import com.example.data.network.ForgeReleaseResolver
import com.example.data.network.NetworkClient
import com.example.data.selfupdate.StoreUpdateNotifier
import com.example.data.selfupdate.StoreUpdateRepository
import com.example.data.updates.UpdateChecker
import com.example.data.updates.UpdateNotifier
import com.example.data.updates.UpdateRepository
import com.example.domain.DownloadTask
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

    val updateRepository: UpdateRepository by lazy {
        UpdateRepository(
            trackedInstallDao = database.trackedInstallDao(),
            cachedUpdateDao = database.cachedUpdateDao(),
            ignoredUpdateDao = database.ignoredUpdateDao(),
            cachedAppDao = database.cachedAppDao(),
            preferences = preferences,
        )
    }

    val updateNotifier: UpdateNotifier by lazy {
        UpdateNotifier(appContext, updateRepository)
    }

    val updateChecker: UpdateChecker by lazy {
        UpdateChecker(
            installedAppsManager = installedAppsManager,
            updateRepository = updateRepository,
            forgeResolver = forgeResolver,
            updateNotifier = updateNotifier,
            preferences = preferences,
        )
    }

    val storeUpdateNotifier: StoreUpdateNotifier by lazy {
        StoreUpdateNotifier(appContext)
    }

    val storeUpdateRepository: StoreUpdateRepository by lazy {
        StoreUpdateRepository(
            context = appContext,
            networkClient = networkClient,
            preferences = preferences,
            notifier = storeUpdateNotifier,
            appInstaller = appInstaller,
        )
    }

    @Volatile
    var onDownloadCompleteCallback: (suspend (DownloadTask) -> Unit)? = null

    val downloadEngine: DownloadEngine by lazy {
        DownloadEngine(
            context = appContext,
            networkClient = networkClient,
            downloadDao = database.downloadDao(),
            onDownloadCompleted = { task -> onDownloadCompleteCallback?.invoke(task) },
        )
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer {
            return instance ?: synchronized(this) {
                instance ?: AppContainer(context.applicationContext).also { instance = it }
            }
        }
    }
}
