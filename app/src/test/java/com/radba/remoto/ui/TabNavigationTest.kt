package com.radba.remoto.ui

import com.radba.remoto.data.Tab
import org.junit.Assert.assertEquals
import org.junit.Test

class TabNavigationTest {
    @Test
    fun movingRightFollowsTheDockOrder() {
        assertEquals(TabMotion(horizontal = 1), tabMotion(Tab.HOME, Tab.APPS))
        assertEquals(TabMotion(horizontal = 1), tabMotion(Tab.APPS, Tab.DISPLAY))
        assertEquals(TabMotion(horizontal = 1), tabMotion(Tab.HOME, Tab.FILES))
    }

    @Test
    fun movingLeftFollowsTheDockOrder() {
        assertEquals(TabMotion(horizontal = -1), tabMotion(Tab.FILES, Tab.APPS))
        assertEquals(TabMotion(horizontal = -1), tabMotion(Tab.DISPLAY, Tab.APPS))
        assertEquals(TabMotion(horizontal = -1), tabMotion(Tab.FILES, Tab.HOME))
    }

    @Test
    fun moreTabsEnterFromTheBottomAndLeaveDownwards() {
        assertEquals(TabMotion(vertical = 1), tabMotion(Tab.HOME, Tab.SETTINGS))
        assertEquals(TabMotion(vertical = 1), tabMotion(Tab.APPS, Tab.LIFE))
        assertEquals(TabMotion(vertical = -1), tabMotion(Tab.SETTINGS, Tab.HOME))
        assertEquals(TabMotion(vertical = -1), tabMotion(Tab.TERMINAL, Tab.FILES))
    }

    @Test
    fun sameTabHasNoMotion() {
        assertEquals(TabMotion(), tabMotion(Tab.HOME, Tab.HOME))
        assertEquals(TabMotion(), tabMotion(Tab.SETTINGS, Tab.SETTINGS))
    }
}
