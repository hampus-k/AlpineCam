package com.alpinecam

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VolumeKeysTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var presses = 0
    private val keys = VolumeKeys().apply {
        active = true
        scope.launch { this@apply.presses.collect { this@VolumeKeysTest.presses++ } }
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun shortPressOnEitherKeyTogglesOnRelease() {
        keys.down(VolumeKey.UP, 1_000)
        assertEquals(0, presses)
        keys.up(VolumeKey.UP, 1_150)
        keys.down(VolumeKey.DOWN, 2_000)
        keys.up(VolumeKey.DOWN, 2_399)
        assertEquals(2, presses)
        assertNull(keys.held.value)
    }

    @Test
    fun holdingZoomsAndNeverToggles() {
        keys.down(VolumeKey.UP, 1_000)
        keys.down(VolumeKey.UP, 1_500) // autorepetering
        assertEquals(HeldKey(VolumeKey.UP, 1_000), keys.held.value)
        keys.up(VolumeKey.UP, 1_550)
        assertNull(keys.held.value)
        assertEquals(0, presses)
    }

    @Test
    fun secondKeyIsIgnoredWhileFirstIsHeld() {
        keys.down(VolumeKey.UP, 1_000)
        keys.down(VolumeKey.DOWN, 1_050)
        keys.up(VolumeKey.DOWN, 1_100)
        assertEquals(VolumeKey.UP, keys.held.value?.key)
        assertEquals(0, presses)
    }

    @Test
    fun canceledOrClosedNeverToggles() {
        keys.down(VolumeKey.DOWN, 1_000)
        keys.up(VolumeKey.DOWN, 1_100, canceled = true)
        keys.down(VolumeKey.UP, 2_000)
        keys.active = false
        assertNull(keys.held.value)
        keys.up(VolumeKey.UP, 2_100)
        assertEquals(0, presses)
    }
}
