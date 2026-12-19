package com.radba.remoto.ui

import com.radba.remoto.data.Tab

/** Dock order, used both by the bottom bar and by the page transition direction. */
internal val PRIMARY_TAB_ORDER = listOf(Tab.HOME, Tab.APPS, Tab.DISPLAY, Tab.FILES)

/** Horizontal (+1 right / -1 left) or vertical (+1 from bottom / -1 from top) page motion. */
internal data class TabMotion(val horizontal: Int = 0, val vertical: Int = 0)

internal fun primaryTabIndex(tab: Tab): Int = PRIMARY_TAB_ORDER.indexOf(tab)

/**
 * Direction follows the dock order for primary tabs; anything opened from the
 * "More" sheet comes from the bottom, and leaving it goes back down.
 */
internal fun tabMotion(from: Tab, to: Tab): TabMotion {
    if (from == to) return TabMotion()
    val fromIndex = primaryTabIndex(from)
    val toIndex = primaryTabIndex(to)
    return when {
        toIndex < 0 -> TabMotion(vertical = 1)
        fromIndex < 0 -> TabMotion(vertical = -1)
        toIndex > fromIndex -> TabMotion(horizontal = 1)
        toIndex < fromIndex -> TabMotion(horizontal = -1)
        else -> TabMotion()
    }
}
