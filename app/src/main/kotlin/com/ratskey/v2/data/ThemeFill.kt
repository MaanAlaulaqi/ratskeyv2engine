package com.ratskey.v2.data

enum class FillMode {
    SOLID,
    LINEAR,
    RADIAL,
}

/** Immutable gradient geometry; values are percentages, independent of device dimensions. */
data class ThemeFill(
    val mode: FillMode = FillMode.SOLID,
    val continuous: Boolean = false,
    val angle: Int = 90,
    val centerX: Int = 50,
    val centerY: Int = 50,
    val radius: Int = 75,
    val colors: List<Int> = listOf(0xff000000.toInt(), 0xffffffff.toInt()),
    val positions: List<Int> = listOf(0, 100),
) {
    init {
        require(colors.size in 2..12 && colors.size == positions.size)
        require(
            positions.first() == 0 &&
                positions.last() == 100 &&
                positions.zipWithNext().all { (a, b) -> a <= b }
        )
        require(angle in 0..359 && centerX in 0..100 && centerY in 0..100 && radius in 10..150)
    }

    fun color(index: Int, value: Int) =
        copy(colors = colors.toMutableList().apply { this[index] = value })

    fun position(index: Int, value: Int) =
        if (index !in 1 until positions.lastIndex) this
        else
            copy(
                positions =
                    positions.toMutableList().apply {
                        this[index] = value.coerceIn(this[index - 1], this[index + 1])
                    }
            )

    fun addStop(): ThemeFill {
        if (colors.size >= 12) return this
        val index = colors.lastIndex
        return copy(
            colors = colors.toMutableList().apply { add(index, this[index - 1]) },
            positions = positions.toMutableList().apply { add(index, (this[index - 1] + 100) / 2) },
        )
    }

    fun removeStop(index: Int) =
        if (colors.size <= 2 || index !in colors.indices) this
        else
            copy(
                colors = colors.filterIndexed { i, _ -> i != index },
                positions =
                    positions
                        .filterIndexed { i, _ -> i != index }
                        .toMutableList()
                        .apply {
                            this[0] = 0
                            this[lastIndex] = 100
                        },
            )

    fun reverse() =
        copy(colors = colors.reversed(), positions = positions.reversed().map { 100 - it })

    companion object {
        fun solid(color: Int) = ThemeFill(colors = listOf(color, color))

        fun legacy(start: Int, end: Int, gradient: String) =
            if (gradient == "Solid") solid(start)
            else
                ThemeFill(
                    FillMode.LINEAR,
                    angle = if (gradient == "Horizontal") 0 else 90,
                    colors = listOf(start, end),
                )
    }
}
