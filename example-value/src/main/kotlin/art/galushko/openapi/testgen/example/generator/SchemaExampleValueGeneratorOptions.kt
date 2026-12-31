package art.galushko.openapi.testgen.example.generator

/**
 * Configuration options for [SchemaExampleValueGenerator].
 *
 * Controls the behavior of example value generation from OpenAPI schemas.
 *
 * Java callers: start from [REQUEST_DEFAULTS] or [RESPONSE_DEFAULTS] and adjust via the
 * `with*` methods instead of the positional constructor:
 *
 * ```java
 * var options = SchemaExampleValueGeneratorOptions.RESPONSE_DEFAULTS.withFullExample(true);
 * ```
 *
 * Note: a generator used through the `ResponseExampleExtractor(SchemaExampleValueGenerator)` constructor takes
 * [includeOptionalExampleProperties], [includeWriteOnly], [includeReadOnly] and [useSchemaExampleFallback] from
 * [RESPONSE_DEFAULTS] and all other options from its configuration.
 *
 * @property maxExampleDepth Maximum depth for recursive schema traversal (default: 50)
 * @property includeOptionalExampleProperties When true, includes optional properties that have explicit examples
 * @property includeWriteOnly When false, excludes writeOnly properties (appropriate for response examples)
 * @property useSchemaExampleFallback When true, falls back to schema.examples and schema.default if no example found
 * @property fullExample When true, generates a complete example: every declared property (required and optional,
 *   regardless of explicit examples) is populated, and every array contains at least one item. For composed schemas
 *   (`oneOf`/`anyOf`), a single variant is produced. `includeWriteOnly` and depth/cycle guards still apply.
 * @property includeReadOnly When false, excludes readOnly properties (appropriate for request examples: OpenAPI says
 *   readOnly properties SHOULD NOT be sent in requests and MAY be omitted even when listed as required)
 * @property maxStringLength Largest string the generator or a boundary rule may allocate; a schema whose `minLength`
 *   exceeds it fails fast and a boundary case above it is reported as unrepresentable instead of being clipped.
 *   Explicit examples and `enum`, `const`, `uuid`, `email`, `date`, and `date-time` values are never cut to it
 * @property maxArrayItems Largest array the generator or a boundary rule may allocate (same policy as [maxStringLength])
 */
public data class SchemaExampleValueGeneratorOptions(
    val maxExampleDepth: Int = DEFAULT_MAX_EXAMPLE_DEPTH,
    val includeOptionalExampleProperties: Boolean = DEFAULT_INCLUDE_OPTIONAL_EXAMPLES,
    val includeWriteOnly: Boolean = DEFAULT_INCLUDE_WRITE_ONLY,
    val useSchemaExampleFallback: Boolean = DEFAULT_USE_SCHEMA_EXAMPLE_FALLBACK,
    val fullExample: Boolean = DEFAULT_FULL_EXAMPLE,
    val includeReadOnly: Boolean = DEFAULT_INCLUDE_READ_ONLY,
    val maxStringLength: Int = DEFAULT_MAX_STRING_LENGTH,
    val maxArrayItems: Int = DEFAULT_MAX_ARRAY_ITEMS,
) {
    init {
        require(maxStringLength > 0) { "maxStringLength must be positive, was $maxStringLength" }
        require(maxArrayItems > 0) { "maxArrayItems must be positive, was $maxArrayItems" }
    }

    /** Returns a copy with [maxExampleDepth] replaced. Java-friendly alternative to `copy`. */
    public fun withMaxExampleDepth(value: Int): SchemaExampleValueGeneratorOptions = copy(maxExampleDepth = value)

    /** Returns a copy with [includeOptionalExampleProperties] replaced. Java-friendly alternative to `copy`. */
    public fun withIncludeOptionalExampleProperties(value: Boolean): SchemaExampleValueGeneratorOptions =
        copy(includeOptionalExampleProperties = value)

    /** Returns a copy with [includeWriteOnly] replaced. Java-friendly alternative to `copy`. */
    public fun withIncludeWriteOnly(value: Boolean): SchemaExampleValueGeneratorOptions = copy(includeWriteOnly = value)

    /** Returns a copy with [includeReadOnly] replaced. Java-friendly alternative to `copy`. */
    public fun withIncludeReadOnly(value: Boolean): SchemaExampleValueGeneratorOptions = copy(includeReadOnly = value)

    /** Returns a copy with [useSchemaExampleFallback] replaced. Java-friendly alternative to `copy`. */
    public fun withUseSchemaExampleFallback(value: Boolean): SchemaExampleValueGeneratorOptions =
        copy(useSchemaExampleFallback = value)

    /** Returns a copy with [fullExample] replaced. Java-friendly alternative to `copy`. */
    public fun withFullExample(value: Boolean): SchemaExampleValueGeneratorOptions = copy(fullExample = value)

    /** Returns a copy with [maxStringLength] replaced. Java-friendly alternative to `copy`. */
    public fun withMaxStringLength(value: Int): SchemaExampleValueGeneratorOptions = copy(maxStringLength = value)

    /** Returns a copy with [maxArrayItems] replaced. Java-friendly alternative to `copy`. */
    public fun withMaxArrayItems(value: Int): SchemaExampleValueGeneratorOptions = copy(maxArrayItems = value)

    public companion object {
        public const val DEFAULT_MAX_EXAMPLE_DEPTH: Int = 50
        public const val DEFAULT_INCLUDE_OPTIONAL_EXAMPLES: Boolean = false
        public const val DEFAULT_INCLUDE_WRITE_ONLY: Boolean = true
        public const val DEFAULT_INCLUDE_READ_ONLY: Boolean = false
        public const val DEFAULT_USE_SCHEMA_EXAMPLE_FALLBACK: Boolean = false
        public const val DEFAULT_FULL_EXAMPLE: Boolean = false
        public const val DEFAULT_MAX_STRING_LENGTH: Int = 10_000
        public const val DEFAULT_MAX_ARRAY_ITEMS: Int = 1_000

        /**
         * Default options for request body generation.
         * Generates required properties, adds optional ones only up to `minProperties`, includes writeOnly fields,
         * and excludes readOnly fields.
         */
        @JvmField
        public val REQUEST_DEFAULTS: SchemaExampleValueGeneratorOptions = SchemaExampleValueGeneratorOptions()

        /**
         * Default options for response body generation.
         * Includes optional properties with examples, excludes writeOnly fields, includes readOnly fields,
         * and falls back to schema examples/defaults.
         */
        @JvmField
        public val RESPONSE_DEFAULTS: SchemaExampleValueGeneratorOptions = SchemaExampleValueGeneratorOptions(
            includeOptionalExampleProperties = true,
            includeWriteOnly = false,
            includeReadOnly = true,
            useSchemaExampleFallback = true,
        )
    }
}
