package art.galushko.openapi.testgen.example.generator.internal

import art.galushko.openapi.testgen.example.openapi.isCanonicalScalar

private const val MAX_CLONE_DEPTH = 64

/** Whether [value] consists only of maps, lists and immutable scalars. A cyclic value is too deep to be cloned. */
internal fun isCloneable(value: Any?, depth: Int = 0): Boolean = when {
    isCanonicalScalar(value) -> true
    depth >= MAX_CLONE_DEPTH -> false
    value is Map<*, *> -> value.all { (key, nested) -> isCanonicalScalar(key) && isCloneable(nested, depth + 1) }
    value is List<*> -> value.all { isCloneable(it, depth + 1) }
    else -> false
}

/** Copies the maps and lists of a [value] that [isCloneable] accepts, so that a change to one array item leaves the others alone. */
internal fun cloneGeneratedValue(value: Any): Any = when (value) {
    is Map<*, *> -> value.mapValues { (_, nested) -> nested?.let(::cloneGeneratedValue) }
    is List<*> -> value.map { item -> item?.let(::cloneGeneratedValue) }
    else -> value
}
