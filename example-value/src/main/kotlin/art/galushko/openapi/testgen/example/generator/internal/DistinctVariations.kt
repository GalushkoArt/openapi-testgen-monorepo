package art.galushko.openapi.testgen.example.generator.internal

/**
 * Collects [size] values from [generate], called with increasing variation indexes, and keeps them pairwise distinct
 * when the schema allows it.
 *
 * Only an explicit item example (variation 0) can equal a later variation, so a single extra variation replaces the
 * repeated value. Array items ignore the variation index, so for them another variation cannot help.
 */
internal fun distinctVariations(size: Int, generate: (variationIndex: Int) -> Any): List<Any> {
    val variations = List(size, generate)
    val distinct = variations.distinctBy(::jsonEqualityKey)
    if (distinct.size == size || variations.first() is List<*>) return variations
    val replaced = (distinct + generate(size)).distinctBy(::jsonEqualityKey)
    return if (replaced.size == size) replaced else variations
}

/** Maps [value] to a key under which JSON-equal values (`7` and `7.0`) are equal. */
internal fun jsonEqualityKey(value: Any?): Any? = when (value) {
    is Number -> value.toString().toBigDecimalOrNull()?.stripTrailingZeros() ?: value
    is Map<*, *> -> value.mapValues { (_, nested) -> jsonEqualityKey(nested) }
    is List<*> -> value.map(::jsonEqualityKey)
    else -> value
}
