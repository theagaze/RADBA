package com.radba.remoto.util

import android.content.Context
import android.content.res.Resources
import androidx.annotation.StringRes

/**
 * Lets low-level classes without a Context (ADB sync, decoders, data defaults)
 * resolve user-visible text in the device language. Initialized once by
 * [com.radba.remoto.RadbaApplication].
 */
object AppStrings {
    @Volatile
    private var resources: Resources? = null

    fun init(context: Context) {
        resources = context.applicationContext.resources
    }

    fun get(@StringRes id: Int, vararg args: Any): String {
        val current = resources ?: return ""
        return runCatching {
            if (args.isEmpty()) current.getString(id) else current.getString(id, *args)
        }.getOrDefault("")
    }
}
