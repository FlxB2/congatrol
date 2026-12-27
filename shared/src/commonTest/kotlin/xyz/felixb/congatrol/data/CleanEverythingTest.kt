package xyz.felixb.congatrol.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CleanEverythingTest {
    private val conga = Conga()
    private val repository = RobotRepository(conga, NoStore).apply { setAddress("robot.local") }

    @Test
    fun afterARoomEverythingIsCleanedWhereverTheRobotStands() =
        runTest {
            listOf("docked", "idle", "error", "paused").forEach { status ->
                repository.cleanRooms(listOf("2"))
                assertEquals(setOf("2"), conga.cleaned)

                conga.status = status
                assertTrue(repository.cleanEverything().isSuccess)
                assertEquals(ALL, conga.cleaned, "from $status")
                assertFalse(repository.starting.value)
            }
        }

    @Test
    fun resumingGoesOnWithTheRoom() =
        runTest {
            repository.cleanRooms(listOf("2"))
            repository.pause()
            repository.start()
            assertEquals(setOf("2"), conga.cleaned)
        }

    @Test
    fun aRobotOnTheDockIsNotStoppedFirst() =
        runTest {
            repository.cleanEverything()
            assertEquals(listOf("start"), conga.actions)
        }

    @Test
    fun aRobotThatDoesNotStopIsNotStarted() =
        runTest {
            conga.status = "idle"
            conga.refuses = "stop"
            assertTrue(repository.cleanEverything().isFailure)
            assertEquals(emptyList(), conga.actions)
            assertFalse(repository.starting.value)
        }

    /** Keeps its cleaning plan the way Congatudo has a Conga keep it. */
    private class Conga : RobotApi {
        var status = "docked"
        var refuses: String? = null
        var cleaned = emptySet<String>()
        val actions = mutableListOf<String>()
        private var plan = ALL

        override suspend fun get(
            address: String,
            path: String,
        ): JsonElement = Json.parseToJsonElement("""[{"__class":"StatusStateAttribute","value":"$status"}]""")

        override suspend fun put(
            address: String,
            path: String,
            body: JsonObject,
        ) {
            val action = body.text("action").orEmpty()
            check(action != refuses) { "refused" }
            actions += action
            when (action) {
                "start_segment_action" -> {
                    plan =
                        body
                            .getValue("segment_ids")
                            .jsonArray
                            .map { it.toString().trim('"') }
                            .toSet()
                    clean()
                }
                "start" -> {
                    if (status == "docked") plan = ALL
                    clean()
                }
                "stop" -> {
                    plan = ALL
                    status = "idle"
                }
                "pause" -> status = "paused"
            }
        }

        private fun clean() {
            cleaned = plan
            status = "cleaning"
        }

        override fun events(
            address: String,
            path: String,
        ): Flow<JsonElement> = emptyFlow()
    }

    private object NoStore : SettingsStore {
        override fun read(key: String): String = ""

        override fun write(
            key: String,
            value: String,
        ) = Unit
    }

    private companion object {
        val ALL = setOf("1", "2", "3")
    }
}
