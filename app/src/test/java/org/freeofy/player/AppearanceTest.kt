// SPDX-License-Identifier: AGPL-3.0-only
package org.freeofy.player

import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.*
import org.junit.Assert.*
import org.junit.Test

class AppearanceTest {
    @Test fun defaultsAndRecovery() {
        val data = mutablePreferencesOf()
        for (s in Setting.entries) data[s.pref] = -99
        data[stringPreferencesKey("appearance.tabs")] = "1000"
        data[stringPreferencesKey("appearance.accent")] = "not rgb"
        val a = Appearance(data)
        assertEquals("429CFF", a.accent)
        assertEquals(listOf(4,1,0,2,3), a.tabs)
        for (s in Setting.entries) assertEquals(s.default, a[s])
        assertEquals(2, a[Setting.Theme])
        assertEquals(0, a[Setting.Start])
        assertEquals(0, a[Setting.Layout])
        assertTrue(a.on(Setting.Next))
        assertTrue(a.on(Setting.Previous))
        assertFalse(a.on(Setting.Queue))
        assertTrue(a.on(Setting.Progress))
        assertEquals(2, a[Setting.PlayerArt])
    }

    @Test fun resetIsIsolated() {
        val other = preferencesOf(stringPreferencesKey("library") to "test", booleanPreferencesKey("wifi") to true,
            stringPreferencesKey("pending") to "job")
        val data = other.toMutablePreferences()
        for (s in Setting.entries) data[s.pref] = s.values.lastIndex
        data[stringPreferencesKey("appearance.tabs")] = "3210"
        data[stringPreferencesKey("appearance.accent")] = "121212"
        val a = Appearance(data)
        assertEquals("121212", a.accent)
        assertEquals(listOf(4,3,2,1,0), a.tabs)
        for (s in Setting.entries) assertEquals(s.values.lastIndex, a[s])
        clearAppearance(data)
        assertEquals(other.asMap(), data.asMap())
    }

    @Test fun accents() {
        for (surface in listOf(Color.Black, Color.White, Color(0xff1d1e28), Color(0xffefedf6)))
            for (raw in listOf(Color.Red,Color.Blue,Color.Green,Color.Black,Color.White,Color.Gray,Color(0xffb3a9ff)))
                assertTrue(contrast(readableAccent(raw, surface), surface) >= 4.5f)
    }
}
