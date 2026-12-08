package app.claudewrapper.locked.ui

/**
 * Pure padding computation for the single `WindowInsetsCompat` owner (F-18).
 *
 * With `SOFT_INPUT_ADJUST_RESIZE`, Android already shrinks the decor content area above the IME.
 * Adding `ime.bottom` as padding on top of that resized window double-counts the keyboard height.
 * Therefore, under `adjustResize`, bottom padding covers only system navigation bar + display cutout;
 * under `adjustNothing`, bottom padding uses `max(systemBars.bottom, cutout.bottom, ime.bottom)`.
 */
object InsetsDecider {
    data class Insets(
        val left: Int = 0,
        val top: Int = 0,
        val right: Int = 0,
        val bottom: Int = 0,
    )

    data class Input(
        val systemBars: Insets,
        val displayCutout: Insets = Insets(),
        val imeBottom: Int = 0,
        val adjustResize: Boolean = true,
        val immersive: Boolean = false,
    )

    fun computePadding(input: Input): Insets {
        if (input.immersive) return Insets()
        val sys = input.systemBars.nonNegative()
        val cut = input.displayCutout.nonNegative()
        val ime = input.imeBottom.coerceAtLeast(0)
        val bottom = if (input.adjustResize) {
            maxOf(sys.bottom, cut.bottom)
        } else {
            maxOf(sys.bottom, cut.bottom, ime)
        }
        return Insets(
            left = maxOf(sys.left, cut.left),
            top = maxOf(sys.top, cut.top),
            right = maxOf(sys.right, cut.right),
            bottom = bottom,
        )
    }

    private fun Insets.nonNegative(): Insets = Insets(
        left.coerceAtLeast(0), top.coerceAtLeast(0), right.coerceAtLeast(0), bottom.coerceAtLeast(0),
    )
}
