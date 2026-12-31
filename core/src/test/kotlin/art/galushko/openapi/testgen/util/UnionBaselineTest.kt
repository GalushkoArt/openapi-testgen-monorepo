package art.galushko.openapi.testgen.util

import art.galushko.openapi.testgen.config.GeneratorConfig
import art.galushko.openapi.testgen.config.TestGenerationEngine.generateReport
import art.galushko.openapi.testgen.config.TestGeneratorExecutionOptionsFactory
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("Negative cases of schemas with oneOf/anyOf branches")
class UnionBaselineTest {

    @Test
    @DisplayName("violate only the mutated constraint and stay valid for a branch, at every nesting level")
    fun casesKeepBranchProperties(@TempDir tmp: Path) {
        val bodies = bodiesByCase(tmp, SPEC)

        assertThat(bodies).isEqualTo(
            mapOf(
                "Missed Required Object Properties name" to
                    """{"kind":"card","number":"n"}""",
                "Null For Required Property name" to
                    """{"kind":"card","name":null,"number":"n"}""",
                "Object Property name Out Of Maximum Length String" to
                    """{"kind":"card","name":"aaaa","number":"n"}""",
                "Object Property owner Object Property tag Out Of Maximum Length String" to
                    """{"kind":"card","name":"a","number":"n","owner":{"id":"i","tag":"aaa"}}""",
                "Object Property parts Array Item Missed Required Object Properties size" to
                    """{"kind":"card","name":"a","number":"n","parts":[{"code":"c"}]}""",
                "Object Property parts Array Item Null For Required Property size" to
                    """{"kind":"card","name":"a","number":"n","parts":[{"code":"c","size":null}]}""",
                "Object Property parts Below Min Items Array" to
                    """{"kind":"card","name":"a","number":"n","parts":[]}""",
            )
        )
    }

    @Test
    @DisplayName("keep the members that a branch adds inside nested objects and array items")
    fun nestedMembersOfBranchesAreKept(@TempDir tmp: Path) {
        val bodies = bodiesByCase(tmp, NESTED_SPEC)

        assertThat(bodies).isEqualTo(
            mapOf(
                "Missed Required Object Properties list" to """{"o":{"a":"a","b":"b"}}""",
                "Missed Required Object Properties o" to """{"list":[{"a":"a","b":"b"}]}""",
                "Null For Required Property list" to """{"list":null,"o":{"a":"a","b":"b"}}""",
                "Null For Required Property o" to """{"list":[{"a":"a","b":"b"}],"o":null}""",
                "Object Property list Array Item Missed Required Object Properties a" to """{"list":[{"b":"b"}],"o":{"a":"a","b":"b"}}""",
                "Object Property list Array Item Null For Required Property a" to """{"list":[{"a":null,"b":"b"}],"o":{"a":"a","b":"b"}}""",
                "Object Property list Array Item Object Property a Out Of Maximum Length String" to
                    """{"list":[{"a":"aa","b":"b"}],"o":{"a":"a","b":"b"}}""",
                "Object Property list Below Min Items Array" to """{"list":[],"o":{"a":"a","b":"b"}}""",
                "Object Property o Missed Required Object Properties a" to """{"list":[{"a":"a","b":"b"}],"o":{"b":"b"}}""",
                "Object Property o Null For Required Property a" to """{"list":[{"a":"a","b":"b"}],"o":{"a":null,"b":"b"}}""",
                "Object Property o Object Property a Out Of Maximum Length String" to """{"list":[{"a":"a","b":"b"}],"o":{"a":"aa","b":"b"}}""",
            )
        )
    }

    @Test
    @DisplayName("keep the items that a branch needs beside the mutated one")
    fun otherItemsOfBranchesAreKept(@TempDir tmp: Path) {
        val bodies = bodiesByCase(tmp, ITEMS_SPEC)

        assertThat(bodies).containsEntry(
            "Object Property more Array Item Object Property a Out Of Maximum Length String",
            """{"more":[{"a":"aa","b":1},{"a":"a","b":1}],"unique":[{"a":"a","b":1},{"a":"b","b":2}]}""",
        ).containsEntry(
            "Object Property unique Array Item Object Property a Out Of Maximum Length String",
            """{"more":[{"a":"a","b":1},{"a":"a","b":1}],"unique":[{"a":"aa","b":1},{"a":"b","b":2}]}""",
        )
    }

    @Test
    @DisplayName("repeat an item with the members that a branch adds")
    fun repeatedItemsStayEqual(@TempDir tmp: Path) {
        assertThat(bodiesByCase(tmp, REPEATED_ITEMS_SPEC)).containsEntry(
            "Object Property rows Non Unique Items Array",
            """{"rows":[{"a":"a","b":1},{"a":"a","b":1},{"a":"c","b":3}]}""",
        )
    }

    @Test
    @DisplayName("are dropped when the chosen branch leaves the mutated property out")
    fun mutationsWithoutEffectAreDropped(@TempDir tmp: Path) {
        val bodies = bodiesByCase(tmp, READ_ONLY_BRANCH_SPEC)

        assertThat(bodies).doesNotContainKey("Missed Required Object Properties id")
        assertThat(bodies.values).doesNotContain("""{"x":"x"}""")
    }

    private fun bodiesByCase(tmp: Path, spec: String): Map<String, String> {
        val report = generateReport(
            TestGeneratorExecutionOptionsFactory.fromConfig(
                GeneratorConfig(
                    specFile = Files.writeString(tmp.resolve("spec.yaml"), spec).toString(),
                    outputDir = tmp.resolve("out").toString(),
                    generator = "test-suite-writer",
                    generatorOptions = mapOf("outputFileName" to "suites.json"),
                )
            )
        )
        val prefix = "Incorrect Request Body: "
        return report.successfulSuites.single().testCases
            .filter { it.name.startsWith(prefix) && !it.name.endsWith("Invalid Type") }
            .associate { it.name.removePrefix(prefix) to jacksonObjectMapper().writeValueAsString(it.body) }
    }

    private companion object {
        private const val REF = "\$ref"

        private fun specOf(schema: String): String = """
            openapi: 3.0.3
            info: { title: t, version: "1" }
            paths:
              /pay:
                post:
                  operationId: pay
                  requestBody: { required: true, content: { application/json: { schema: $schema } } }
                  responses: { "200": { description: ok }, "400": { description: bad } }
        """.trimIndent()

        private const val A = "{ type: object, required: [a], properties: { a: { type: string, maxLength: 1 } } }"
        private const val WITH_B = "{ type: object, required: [b], properties: { b: { type: string, example: b } } }"
        private const val WITH_C = "{ type: object, required: [c], properties: { c: { type: string } } }"
        private val NESTED_SPEC = specOf(
            "{ type: object, required: [o, list], properties: { o: $A, list: { type: array, minItems: 1, items: $A } }, anyOf: [" +
                "{ properties: { o: $WITH_B, list: { type: array, items: $WITH_B } } }, { properties: { o: $WITH_C } }] }"
        )
        private const val WITH_NUMBER = "{ type: object, required: [b], properties: { b: { type: integer } } }"
        private val ITEMS_SPEC = specOf(
            "{ type: object, required: [more, unique], properties: { more: { type: array, minItems: 1, items: $A }, " +
                "unique: { type: array, minItems: 2, items: $A } }, anyOf: [{ properties: { more: { type: array, minItems: 2, items: $WITH_NUMBER }, " +
                "unique: { type: array, uniqueItems: true, items: $WITH_NUMBER } } }, { properties: { more: { type: array, items: $WITH_C } } }] }"
        )
        private val REPEATED_ITEMS_SPEC = specOf(
            "{ type: object, required: [rows], properties: { rows: { type: array, minItems: 2, uniqueItems: true, example: [{ a: x }, { a: y }], " +
                "items: { type: object, required: [a], properties: { a: { type: string } } } } }, " +
                "anyOf: [{ properties: { rows: { type: array, minItems: 3, items: $WITH_NUMBER } } }, { properties: { rows: { type: array, maxItems: 2 } } }] }"
        )
        private val READ_ONLY_BRANCH_SPEC = specOf(
            "{ type: object, required: [id], properties: { id: { type: string } }, oneOf: [" +
                "{ required: [x], properties: { id: { type: string, readOnly: true }, x: { type: string, example: x } } }, " +
                "{ required: [y], properties: { id: { type: string, readOnly: true }, y: { type: string } } }] }"
        )
        private val SPEC = """
            openapi: 3.0.3
            info: { title: t, version: "1" }
            paths:
              /pay:
                post:
                  operationId: pay
                  requestBody:
                    required: true
                    content:
                      application/json:
                        schema: { $REF: '#/components/schemas/Payment' }
                  responses: { "200": { description: ok }, "400": { description: bad } }
            components:
              schemas:
                Payment:
                  type: object
                  required: [name]
                  properties:
                    name: { type: string, maxLength: 3 }
                    kind: { type: string }
                    owner:
                      type: object
                      properties: { tag: { type: string, maxLength: 2, example: t } }
                      anyOf: [{ $REF: '#/components/schemas/ById' }, { $REF: '#/components/schemas/ByMail' }]
                    parts:
                      type: array
                      minItems: 1
                      items:
                        type: object
                        required: [size]
                        properties: { size: { type: string, example: s } }
                        oneOf: [{ required: [code], properties: { code: { type: string, example: c } } }, { required: [sku], properties: { sku: { type: string } } }]
                  oneOf:
                    - { required: [kind, number], properties: { kind: { type: string, enum: [card] }, number: { type: string, example: n } } }
                    - { required: [kind, iban], properties: { kind: { type: string, enum: [bank] }, iban: { type: string } } }
                ById: { type: object, required: [id], properties: { id: { type: string, example: i } } }
                ByMail: { type: object, required: [mail], properties: { mail: { type: string } } }
        """.trimIndent()
    }
}
