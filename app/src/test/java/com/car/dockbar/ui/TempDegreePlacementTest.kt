package com.car.dockbar.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TempDegreePlacementTest {

    @Test
    fun placesDegreeCenterAtSubRightAndMainTop() {
        val origin = TempDegreePlacement.computeOrigin(
            mainInkTopY = 10.0f,
            subInkRightX = 48.35f,
            degBoundsLeft = 0.50f,
            degBoundsTop = -10.47f,
            degBoundsRight = 5.34f,
            degBoundsBottom = -5.75f
        )
        // Degree glyph local center = ((0.50 + 5.34)/2, (-10.47 + -5.75)/2) = (2.92, -8.11)
        assertEquals(48.35f - 2.92f, origin.drawX, 0.01f)
        assertEquals(10.0f - (-8.11f), origin.drawBaselineY, 0.01f)

        // Resulting bottom-left 1/4 cut lines align with main top and sub right
        val renderedCenterX = origin.drawX + (0.50f + 5.34f) / 2f
        val renderedCenterY = origin.drawBaselineY + (-10.47f + -5.75f) / 2f
        assertEquals(48.35f, renderedCenterX, 0.01f)
        assertEquals(10.0f, renderedCenterY, 0.01f)
    }

    @Test
    fun temperatureModeClassificationSeparatesNumericFromExtremesAndFan() {
        assertTrue(TempDegreePlacement.isNumericTemperature(main = "22", sub = ".5", unit = "°"))
        assertTrue(TempDegreePlacement.isNumericTemperature(main = "22", sub = null, unit = "°"))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "HI", sub = null, unit = null))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "LO", sub = null, unit = null))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "--", sub = null, unit = null))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "3", sub = null, unit = "档"))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "3", sub = null, unit = "A"))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "AUTO", sub = null, unit = null))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "OFF", sub = null, unit = null))
    }

    @Test
    fun integerTempUsesSameSubPlaceholderAsDecimalTemp() {
        assertEquals(".5", TempDegreePlacement.SUB_PLACEHOLDER)
    }
}
