package com.bigong.oguri.core.analytics

import android.os.Build
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.bigong.oguri.core.platform.OguriPlatformContextHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal actual fun analyticsDevice(): AnalyticsDevice {
    val context = OguriPlatformContextHolder.applicationContext
    val version = context?.let { runCatching { it.packageManager.getPackageInfo(it.packageName, 0).versionName }.getOrNull() }
    return AnalyticsDevice("Android", version, Build.VERSION.RELEASE, Build.MANUFACTURER, Build.MODEL)
}

internal actual fun readAnalyticsStorage(key: String): String? =
    runCatching { OguriPlatformContextHolder.applicationContext?.noBackupFilesDir?.resolve(key)?.readText() }.getOrNull()

internal actual fun writeAnalyticsStorage(key: String, value: String) {
    val directory = OguriPlatformContextHolder.applicationContext?.noBackupFilesDir ?: return
    runCatching {
        val target = directory.resolve(key)
        val temporary = directory.resolve("$key.tmp")
        temporary.writeText(value)
        temporary.renameTo(target)
    }
}

internal actual suspend fun playInstallCampaign(): AnalyticsCampaignLink? {
    val context = OguriPlatformContextHolder.applicationContext ?: return null
    val client = InstallReferrerClient.newBuilder(context).build()
    val referrer = CompletableDeferred<String?>()
    return try {
        client.startConnection(object : InstallReferrerStateListener {
            override fun onInstallReferrerSetupFinished(responseCode: Int) {
                val value = if (responseCode == InstallReferrerClient.InstallReferrerResponse.OK) {
                    runCatching { client.installReferrer.installReferrer }.getOrNull()
                } else null
                referrer.complete(value)
            }

            override fun onInstallReferrerServiceDisconnected() {
                referrer.complete(null)
            }
        })
        withTimeoutOrNull(3_000L) { referrer.await() }?.let(::analyticsCampaignFromQuery)
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        null
    } finally {
        runCatching { client.endConnection() }
    }
}
