package art.galushko.openapi.testgen.example.util

/**
 * Computes the Cartesian product of multiple lists, generating all possible combinations
 * by selecting one element from each input list.
 *
 * For example, given lists [[1, 2], [3, 4]], the result would be [[1, 3], [1, 4], [2, 3], [2, 4]].
 *
 * @receiver A list of lists containing elements of type [T]
 * @return A list containing all possible combinations, where each combination is a list
 *         containing one element from each input list
 *
 * Performance characteristics:
 * - Time complexity: O(n * m) where n is the total number of output combinations and m is the number of input lists
 * - Space complexity: O(n * m) for storing all combinations
 */
public fun <T> List<List<T>>.cartesianProduct(): List<List<T>> {
    if (this.isEmpty()) return emptyList()

    var totalSize = 1L
    for (i in this.indices) {
        val dimensionSize = this[i].size
        if (dimensionSize == 0) return emptyList()
        check(totalSize <= MAX_CARTESIAN_PRODUCT_SIZE / dimensionSize) {
            "Cartesian product size exceeds maximum supported capacity ($MAX_CARTESIAN_PRODUCT_SIZE)"
        }
        totalSize *= dimensionSize
    }

    val arity = this.size
    if (totalSize == 1L) {
        return listOf(List(arity) { this[it][0] })
    }

    val result = ArrayList<List<T>>(minOf(totalSize, INITIAL_CAPACITY_CAP).toInt())
    val indices = IntArray(arity)
    while (true) {
        val combination = ArrayList<T>(arity)
        for (axis in 0 until arity) {
            combination.add(this[axis][indices[axis]])
        }
        result.add(combination)

        var axis = arity - 1
        while (axis >= 0) {
            indices[axis]++
            if (indices[axis] < this[axis].size) {
                break
            }
            indices[axis] = 0
            axis--
        }
        if (axis < 0) break
    }
    return result
}

private const val MAX_CARTESIAN_PRODUCT_SIZE: Long = Int.MAX_VALUE.toLong()
private const val INITIAL_CAPACITY_CAP: Long = 65_536L
