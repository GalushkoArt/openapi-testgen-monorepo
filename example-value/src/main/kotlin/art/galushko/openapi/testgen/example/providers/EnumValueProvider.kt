package art.galushko.openapi.testgen.example.providers

import art.galushko.openapi.testgen.example.openapi.ExampleValueNormalizer
import art.galushko.openapi.testgen.example.spi.SchemaValueProvider
import io.swagger.v3.oas.models.media.Schema

/**
 * Provides values from schema enum definitions.
 *
 * Cycles through non-null enum values based on variationIndex and normalizes the selected value.
 */
public class EnumValueProvider : SchemaValueProvider {
    override fun provide(schema: Schema<*>, variationIndex: Int): Any? {
        val enumValues = schema.enum
        if (enumValues.isNullOrEmpty()) {
            return null
        }
        val nonNullValues = enumValues.filter { !ExampleValueNormalizer.isNullLike(it) }
        if (nonNullValues.isEmpty()) {
            return null
        }
        val index = Math.floorMod(variationIndex, nonNullValues.size)
        return ExampleValueNormalizer.normalize(nonNullValues[index], schema)
    }
}
