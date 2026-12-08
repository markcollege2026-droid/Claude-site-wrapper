package app.claudewrapper.locked.ui

import app.claudewrapper.locked.ui.InsetsDecider.Insets
import app.claudewrapper.locked.ui.InsetsDecider.Input
import org.junit.Assert.assertEquals
import org.junit.Test

class InsetsDeciderTest {
    @Test
    fun adjustResizeNeverDoubleCountsImeBottom() {
        val p = InsetsDecider.computePadding(
            Input(
                systemBars = Insets(left = 0, top = 80, right = 0, bottom = 48),
                imeBottom = 320,
                adjustResize = true,
            ),
        )
        assertEquals(Insets(left = 0, top = 80, right = 0, bottom = 48), p)
    }

    @Test
    fun adjustNothingUsesImeBottomWhenKeyboardCoversWindow() {
        val p = InsetsDecider.computePadding(
            Input(systemBars = Insets(top = 80, bottom = 48), imeBottom = 320, adjustResize = false),
        )
        assertEquals(320, p.bottom)
    }

    @Test
    fun cutoutAndSystemBarsUseComponentWiseMaxAndClampNegatives() {
        val p = InsetsDecider.computePadding(
            Input(
                systemBars = Insets(left = -5, top = 60, right = 0, bottom = 40),
                displayCutout = Insets(left = 24, top = 90, right = 12, bottom = -1),
                imeBottom = 300,
                adjustResize = true,
            ),
        )
        assertEquals(Insets(left = 24, top = 90, right = 12, bottom = 40), p)
    }

    @Test
    fun immersiveModeClearsContainerPadding() {
        val p = InsetsDecider.computePadding(
            Input(systemBars = Insets(10, 80, 10, 48), displayCutout = Insets(top = 100), immersive = true),
        )
        assertEquals(Insets(), p)
    }
}
