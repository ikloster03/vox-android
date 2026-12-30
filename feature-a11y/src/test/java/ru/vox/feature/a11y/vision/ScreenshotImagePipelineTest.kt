package ru.vox.feature.a11y.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenshotImagePipelineTest {

    @Test
    fun landscapeFullHd_scalesLongestSideTo1024() {
        assertEquals(1024 to 576, ScreenshotImagePipeline.targetDimensions(1920, 1080))
    }

    @Test
    fun portraitFullHd_scalesLongestSideTo1024() {
        assertEquals(576 to 1024, ScreenshotImagePipeline.targetDimensions(1080, 1920))
    }

    @Test
    fun alreadySmall_isUnchanged() {
        assertEquals(800 to 600, ScreenshotImagePipeline.targetDimensions(800, 600))
        assertEquals(1024 to 1024, ScreenshotImagePipeline.targetDimensions(1024, 1024))
    }

    @Test
    fun squareOversize_becomesMaxSide() {
        assertEquals(1024 to 1024, ScreenshotImagePipeline.targetDimensions(2048, 2048))
    }

    @Test
    fun zeroAndNegative_areSafe() {
        assertEquals(0 to 0, ScreenshotImagePipeline.targetDimensions(0, 1080))
        assertEquals(0 to 0, ScreenshotImagePipeline.targetDimensions(1920, 0))
        assertEquals(0 to 0, ScreenshotImagePipeline.targetDimensions(0, 0))
        assertEquals(0 to 0, ScreenshotImagePipeline.targetDimensions(-10, 20))
        assertEquals(0 to 0, ScreenshotImagePipeline.targetDimensions(100, 100, maxSide = 0))
    }

    @Test
    fun customMaxSide_isHonored() {
        assertEquals(512 to 288, ScreenshotImagePipeline.targetDimensions(1920, 1080, maxSide = 512))
    }

    @Test
    fun constants_matchProductBudget() {
        assertEquals(1024, ScreenshotImagePipeline.MAX_SIDE_PX)
        assertEquals(72, ScreenshotImagePipeline.JPEG_QUALITY)
    }
}
