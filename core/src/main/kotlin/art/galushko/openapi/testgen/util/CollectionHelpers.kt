package art.galushko.openapi.testgen.util

import art.galushko.openapi.testgen.example.util.cartesianProduct as exampleCartesianProduct
import art.galushko.openapi.testgen.model.KeyValuePair

private const val MAX_SUBSET_ELEMENTS = 16

/** Returns a copy of the map without the entry for [name]. */
public fun <V> Map<String, V>.remove(name: String): MutableMap<String, V> = this.toMutableMap().also { it.remove(name) }

/** Returns a copy of the map without the entries for [names]. */
public fun <V> Map<String, V>.remove(names: List<String>): MutableMap<String, V> = this.toMutableMap().also { names.forEach { name -> it.remove(name) } }

/** Returns a copy of the map with [pair] added; a value that the key already has is replaced. */
public fun <V> Map<String, V>.addOrReplace(pair: Pair<String, V>): Map<String, V> = this + pair

/** Returns a copy of the map with [pairs] added; values that the keys already have are replaced. */
public fun <V> Map<String, V>.addOrReplace(pairs: List<Pair<String, V>>): Map<String, V> = this + pairs

/** Returns the list without the entries for [key]. */
public fun <T> List<KeyValuePair<String, T>>.remove(key: String, ignoringCase: Boolean = false): List<KeyValuePair<String, T>> =
    this.filter { !it.key.equals(key, ignoringCase) }

/** Returns the list without the entries for [keys]. */
public fun <T> List<KeyValuePair<String, T>>.remove(keys: List<String>, ignoringCase: Boolean = false): List<KeyValuePair<String, T>> {
    fun comparable(key: String) = if (ignoringCase) key.lowercase() else key
    val removed = keys.mapTo(HashSet(), ::comparable)
    return this.filter { comparable(it.key) !in removed }
}

/** Returns the list with [pair] at the end instead of the entries that have the same key. */
public fun <T : Any?> List<KeyValuePair<String, T>>.addOrReplace(
    pair: KeyValuePair<String, T>,
    ignoringCase: Boolean = false,
): MutableList<KeyValuePair<String, T>> = this.remove(pair.key, ignoringCase).toMutableList().also { it.add(pair) }

/** Returns the list with [pairs] at the end instead of the entries that have the same keys. */
public fun <T : Any?> List<KeyValuePair<String, T>>.addOrReplace(
    pairs: List<KeyValuePair<String, T>>,
    ignoringCase: Boolean = false,
): MutableList<KeyValuePair<String, T>> = this.remove(pairs.map { it.key }, ignoringCase).toMutableList().also { it.addAll(pairs) }

/**
 * Returns the subsets of [elements] in ascending order of their bit mask, where bit `i` stands for element `i`:
 * `[1, 2, 3]` gives `[[1], [2], [1, 2], [3], [1, 3], [2, 3]]`.
 *
 * @param includeCompleteSet whether the result contains the subset with all elements
 * @param includeEmptySet whether the result contains the empty subset
 * @throws IllegalArgumentException if [elements] has more than 16 entries, because the number of subsets doubles with each entry
 */
public fun <T> getSubsetsOfValues(elements: List<T>, includeCompleteSet: Boolean = false, includeEmptySet: Boolean = false): List<List<T>> =
    subsetSequence(elements, includeCompleteSet, includeEmptySet).toList()

/** Lazy form of [getSubsetsOfValues], so that the auth rules do not hold all subsets at once. */
internal fun <T> subsetSequence(elements: List<T>, includeCompleteSet: Boolean = false, includeEmptySet: Boolean = false): Sequence<List<T>> {
    val n = elements.size
    require(n <= MAX_SUBSET_ELEMENTS) {
        "Cannot enumerate subsets of $n elements (limit: $MAX_SUBSET_ELEMENTS); reduce the number of security schemes or scopes"
    }
    val firstMask = if (includeEmptySet) 0 else 1
    val endMask = if (includeCompleteSet) 1 shl n else (1 shl n) - 1
    return (firstMask until endMask).asSequence().map { mask ->
        elements.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
    }
}

/** Returns all combinations that take one element from each list: `[[1, 2], [3, 4]]` gives `[[1, 3], [1, 4], [2, 3], [2, 4]]`. */
public fun <T> List<List<T>>.cartesianProduct(): List<List<T>> = exampleCartesianProduct()
