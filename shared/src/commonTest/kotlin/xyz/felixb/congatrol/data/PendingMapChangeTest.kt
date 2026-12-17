package xyz.felixb.congatrol.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * A robot may hold a new map until it is accepted or rejected, and show no rooms meanwhile. The app
 * has to say so and answer, or the rooms stay gone with nothing to be done about it.
 */
class PendingMapChangeTest {
    private suspend fun DemoRobotApi.pending(): Boolean =
        get(DemoRobotApi.ADDRESS, "robot/capabilities/PendingMapChangeHandlingCapability").jsonObject["pending"]!!.jsonPrimitive.boolean

    private suspend fun DemoRobotApi.answer(action: String) =
        put(DemoRobotApi.ADDRESS, "robot/capabilities/PendingMapChangeHandlingCapability", buildJsonObject { put("action", action) })

    @Test
    fun theInventedRobotHoldsNoMapChangeUnlessToldTo() =
        runTest {
            assertFalse(DemoRobotApi().pending())
            assertTrue(DemoRobotApi(mapChangePending = true).pending())
        }

    @Test
    fun theInventedRobotLetsGoOfItOnceAnswered() =
        runTest {
            for (action in listOf("accept", "reject")) {
                val robot = DemoRobotApi(mapChangePending = true)
                robot.answer(action)
                assertFalse(robot.pending(), action)
            }
            assertFailsWith<IllegalArgumentException> { DemoRobotApi(mapChangePending = true).answer("maybe") }
        }

    @Test
    fun aWaitingMapChangeIsInTheSnapshotUntilItIsAnswered() =
        // The robot is asked on another dispatcher; a timeout must not run on the test's own, skipped, clock.
        runTest {
            withContext(Dispatchers.Default) {
                withTimeout(30.seconds) {
                    val repository = RobotRepository(DemoRobotApi(mapChangePending = true), MemoryStore())
                    repository.setAddress("robot.local")
                    assertTrue(repository.snapshot { true }.mapChangePending)

                    assertTrue(repository.acceptMapChange().isSuccess)
                    assertFalse(repository.snapshot { !it.mapChangePending }.mapChangePending)
                }
            }
        }

    @Test
    fun rejectingItIsAnswered() =
        runTest {
            withContext(Dispatchers.Default) {
                withTimeout(30.seconds) {
                    val repository = RobotRepository(DemoRobotApi(mapChangePending = true), MemoryStore())
                    repository.setAddress("robot.local")
                    assertTrue(repository.snapshot { true }.mapChangePending)

                    assertTrue(repository.rejectMapChange().isSuccess)
                    assertFalse(repository.snapshot { !it.mapChangePending }.mapChangePending)
                }
            }
        }

    @Test
    fun anAnswerIsSentAsTheRobotExpectsIt() =
        runTest {
            val sent = mutableListOf<Pair<String, JsonObject>>()
            val robot =
                object : RobotApi by DemoRobotApi(mapChangePending = true) {
                    override suspend fun put(
                        address: String,
                        path: String,
                        body: JsonObject,
                    ) {
                        sent += path to body
                    }
                }
            val repository = RobotRepository(robot, MemoryStore())
            repository.setAddress("robot.local")

            repository.acceptMapChange()
            repository.rejectMapChange()

            val path = "robot/capabilities/PendingMapChangeHandlingCapability"
            assertEquals(
                listOf(
                    path to buildJsonObject { put("action", "accept") },
                    path to buildJsonObject { put("action", "reject") },
                ),
                sent,
            )
        }

    /** The first connected reading that [matches], waiting for it. */
    private suspend fun RobotRepository.snapshot(matches: (RobotSnapshot) -> Boolean): RobotSnapshot =
        (connection.first { it is Connection.Connected && matches(it.robot) } as Connection.Connected).robot

    private class MemoryStore : SettingsStore {
        private val values = mutableMapOf<String, String>()

        override fun read(key: String): String = values[key].orEmpty()

        override fun write(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }
}
