package io.github.mariokovacevic.baresipkit.compose

import io.github.mariokovacevic.baresipkit.compose.PictureInPictureGeometry.Bounds
import io.github.mariokovacevic.baresipkit.compose.PictureInPictureGeometry.Ratio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureInPictureGeometryTest {
    @Test
    fun ordinaryVideoKeepsItsRatio() {
        assertEquals(Ratio(1280, 720), PictureInPictureGeometry.ratio(1280, 720))
        assertEquals(Ratio(480, 640), PictureInPictureGeometry.ratio(480, 640))
    }

    @Test
    fun extremeVideoIsLimitedToWhatAndroidAccepts() {
        assertEquals(Ratio(239, 100), PictureInPictureGeometry.ratio(3000, 1000))
        assertEquals(Ratio(100, 239), PictureInPictureGeometry.ratio(1000, 3000))
        assertEquals(Ratio(239, 100), PictureInPictureGeometry.ratio(239, 100))
    }

    @Test
    fun videoWithoutSizeHasNoRatio() {
        assertNull(PictureInPictureGeometry.ratio(0, 720))
        assertNull(PictureInPictureGeometry.ratio(1280, 0))
    }

    @Test
    fun onlyAFullScreenWindowFillsTheScreen() {
        assertTrue(PictureInPictureGeometry.fills(1080, 2400, 1080, 2400))
        assertTrue(PictureInPictureGeometry.fills(2400, 1080, 1080, 2400))
        assertTrue(PictureInPictureGeometry.fills(1080, 2316, 1440, 3088))
        assertFalse(PictureInPictureGeometry.fills(1080, 608, 1080, 2400))
        assertFalse(PictureInPictureGeometry.fills(1080, 1080, 1080, 2400))
    }

    @Test
    fun fittedPictureIsCenteredInTheView() {
        assertEquals(Bounds(0, 700, 1000, 1300), PictureInPictureGeometry.fitted(Bounds(0, 0, 1000, 2000), 500, 300))
        assertEquals(Bounds(850, 50, 1150, 650), PictureInPictureGeometry.fitted(Bounds(0, 50, 2000, 650), 1, 2))
        assertEquals(Bounds(5, 5, 5, 5), PictureInPictureGeometry.fitted(Bounds(5, 5, 5, 5), 500, 300))
    }
}
