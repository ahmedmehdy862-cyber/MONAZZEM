package com.focusstudy.poc

import android.content.Context

/**
 * Device Owner suspension was removed in 0.35.2: it needed an empty device-admin component that
 * Play Protect treats as a risk signal for a sideloaded app, and almost nobody can provision it
 * (it needs a computer and adb). App blocking is unchanged: the accessibility overlay hides the
 * blocked app and the local VPN drops its traffic. These stubs keep the session engine and the
 * settings screen unchanged.
 */
object DeviceOwnerController {
    fun isDeviceOwner(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false
    fun suspend(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") packages: Set<String>): Int = 0
    fun unsuspendAll(@Suppress("UNUSED_PARAMETER") context: Context) {}
    fun hasSuspended(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false
}
