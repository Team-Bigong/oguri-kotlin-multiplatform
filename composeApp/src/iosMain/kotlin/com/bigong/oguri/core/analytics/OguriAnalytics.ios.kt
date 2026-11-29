package com.bigong.oguri.core.analytics

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIDevice
import platform.posix.uname
import platform.posix.utsname

@OptIn(ExperimentalForeignApi::class)
internal actual fun analyticsDevice(): AnalyticsDevice {
    val model = memScoped {
        val deviceName = alloc<utsname>()
        if (uname(deviceName.ptr) == 0) deviceName.machine.toKString() else null
    }
    return AnalyticsDevice(
        "iOS",
        NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String,
        UIDevice.currentDevice.systemVersion,
        "Apple",
        model,
    )
}

internal actual fun readAnalyticsStorage(key: String): String? = NSUserDefaults.standardUserDefaults.stringForKey(key)

internal actual fun writeAnalyticsStorage(key: String, value: String) {
    NSUserDefaults.standardUserDefaults.setObject(value, forKey = key)
}

internal actual suspend fun playInstallCampaign(): AnalyticsCampaignLink? = null
