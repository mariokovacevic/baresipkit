package io.github.mariokovacevic.baresipkit.compose

internal object PictureInPictureGeometry {
    private const val LONGEST = 239
    private const val SHORTEST = 100

    data class Ratio(
        val width: Int,
        val height: Int,
    )

    data class Bounds(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    )

    fun ratio(
        width: Int,
        height: Int,
    ): Ratio? =
        when {
            width <= 0 || height <= 0 -> null
            width.toLong() * SHORTEST > height.toLong() * LONGEST -> Ratio(LONGEST, SHORTEST)
            height.toLong() * SHORTEST > width.toLong() * LONGEST -> Ratio(SHORTEST, LONGEST)
            else -> Ratio(width, height)
        }

    fun fills(
        width: Int,
        height: Int,
        screenWidth: Int,
        screenHeight: Int,
    ): Boolean = 2L * width * height > screenWidth.toLong() * screenHeight

    fun fitted(
        bounds: Bounds,
        width: Int,
        height: Int,
    ): Bounds {
        val boxWidth = bounds.right - bounds.left
        val boxHeight = bounds.bottom - bounds.top
        if (width <= 0 || height <= 0 || boxWidth <= 0 || boxHeight <= 0) return bounds
        val scale = minOf(boxWidth.toDouble() / width, boxHeight.toDouble() / height)
        val shownWidth = (width * scale).toInt()
        val shownHeight = (height * scale).toInt()
        val left = bounds.left + (boxWidth - shownWidth) / 2
        val top = bounds.top + (boxHeight - shownHeight) / 2
        return Bounds(left, top, left + shownWidth, top + shownHeight)
    }
}
