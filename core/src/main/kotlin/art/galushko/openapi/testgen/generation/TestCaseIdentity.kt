package art.galushko.openapi.testgen.generation

import art.galushko.openapi.testgen.model.TestCase

/**
 * Case identity and display-name uniqueness within one operation.
 *
 * Identity is the full request plus expectation (everything except `name` and `rule`): two cases that send
 * the same request and expect the same response are the same test, whatever produced them. After
 * deduplication, display names are made unique with a ` #n` suffix so that generators can derive unique
 * method names and the writer's name-keyed merge stays stable.
 */
internal object TestCaseIdentity {
    fun normalize(cases: List<TestCase>): List<TestCase> {
        val distinct = cases.distinctBy { it.copy(name = "", rule = null) }
        val taken = distinct.mapTo(HashSet()) { it.name }
        val lastNumbers = HashMap<String, Int>()
        return distinct.map { case ->
            val lastNumber = lastNumbers.putIfAbsent(case.name, 1) ?: return@map case
            val number = generateSequence(lastNumber + 1) { it + 1 }.first { taken.add("${case.name} #$it") }
            lastNumbers[case.name] = number
            case.copy(name = "${case.name} #$number")
        }
    }
}
