package art.galushko.openapi.testgen.example.providers

import art.galushko.openapi.testgen.example.openapi.ExampleValueNormalizer
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import io.swagger.v3.oas.models.media.Schema

/**
 * Provides constant values defined in schema.
 *
 * Returns the normalized const value if present and non-null, null otherwise.
 */
public class ConstValueProvider : SchemaValueProvider {
    override fun provide(schema: Schema<*>, variationIndex: Int): Any? {
        return ExampleValueNormalizer.normalize(schema.const, schema)
    }
}
