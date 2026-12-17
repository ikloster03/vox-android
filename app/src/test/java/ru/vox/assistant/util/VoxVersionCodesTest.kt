package ru.vox.assistant.util

import org.junit.Assert.assertEquals
import org.junit.Test

class VoxVersionCodesTest {

    @Test
    fun semVerToVersionCode_examples() {
        assertEquals(100, VoxVersionCodes.fromVersionName("0.1.0"))
        assertEquals(200, VoxVersionCodes.fromVersionName("0.2.0"))
        assertEquals(201, VoxVersionCodes.fromVersionName("0.2.1"))
        assertEquals(10_203, VoxVersionCodes.fromVersionName("1.2.3"))
        assertEquals(10_000, VoxVersionCodes.fromVersionName("1.0.0"))
    }

    @Test
    fun stripsLeadingVAndFloorsAtOne() {
        assertEquals(200, VoxVersionCodes.fromVersionName("v0.2.0"))
        assertEquals(1, VoxVersionCodes.fromVersionName("not-a-version"))
        assertEquals(1, VoxVersionCodes.fromVersionName("0.0.0"))
    }
}
