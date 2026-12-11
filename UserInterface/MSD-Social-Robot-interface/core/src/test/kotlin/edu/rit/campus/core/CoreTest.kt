package edu.rit.campus.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class CoreTest {
    @Test fun searchSupportsAbbreviationsAliasesAndMultipleTerms() {
        val places = DemoCatalog.value.places
        assertEquals("golisano", searchPlaces(places, " gol ").single().id)
        assertEquals("wallace", searchPlaces(places, "books study").single().id)
        assertTrue(searchPlaces(places, "xyz").isEmpty())
        assertTrue(searchPlaces(places, "library", "Dining").isEmpty())
        assertEquals(places, searchPlaces(places, "  "))
    }
    @Test fun catalogIdentifiersAreUniqueAndJsonRoundTrips() {
        val c = DemoCatalog.value
        assertEquals(c.places.size, c.places.map { it.id }.distinct().size)
        assertEquals(c, Json.decodeFromString<CampusCatalog>(Json.encodeToString(c)))
        assertTrue(c.isDemo)
        assertTrue(c.dining.all { it.sourceUrl.startsWith("https://www.rit.edu/") })
    }
    @Test fun assistantRoutesSupportedQuestionsWithoutPretendingToBeLive() = runTest {
        val assistant = DemoAssistant(0)
        assertEquals(Section.DINING, assistant.ask("Where can I get coffee?").section)
        assertEquals(Section.SHUTTLES, assistant.ask("Where is the shuttle?").section)
        assertEquals("wallace", assistant.ask("Where is the library?").placeId)
        assertNull(assistant.ask("Drive into the crowd").section)
        assertTrue(assistant.ask("What's the next bus?").text.contains("illustrative"))
        assertTrue(assistant.ask("Is it raining?").text.contains("scripted"))
    }
    @Test fun assistantRejectsEmptyAndOversizedInput() = runTest {
        assertFailsWith<IllegalArgumentException> { DemoAssistant(0).ask(" ") }
        assertFailsWith<IllegalArgumentException> { DemoAssistant(0).ask("a".repeat(501)) }
    }
    @Test fun simulatedJourneyCompletesInOrder() = runTest {
        val robot = DemoRobot(this)
        robot.previewJourney("sau")
        assertEquals(JourneyStage.PLANNING, robot.status.value.stage)
        advanceTimeBy(1601)
        assertEquals(JourneyStage.MOVING, robot.status.value.stage)
        advanceUntilIdle()
        assertEquals(JourneyStage.ARRIVED, robot.status.value.stage)
        assertTrue(robot.status.value.simulated)
    }
    @Test fun cancelAndDisconnectCannotBeOverwrittenByOldTimers() = runTest {
        val robot = DemoRobot(this)
        robot.previewJourney("wallace")
        advanceTimeBy(1700)
        robot.cancelJourney()
        advanceUntilIdle()
        assertEquals(JourneyStage.IDLE, robot.status.value.stage)
        assertNull(robot.status.value.destinationId)
        robot.previewJourney("sau")
        robot.setConnected(false)
        advanceUntilIdle()
        assertEquals(Connection.DISCONNECTED, robot.status.value.connection)
        assertEquals(JourneyStage.IDLE, robot.status.value.stage)
        assertFailsWith<IllegalStateException> { robot.previewJourney("sau") }
    }
    @Test fun newTripReplacesOldOneAndRejectsUnknownDestinations() = runTest {
        val robot = DemoRobot(this)
        assertFailsWith<IllegalArgumentException> { robot.previewJourney("fake") }
        robot.previewJourney("wallace")
        advanceTimeBy(1800)
        robot.previewJourney("sau")
        advanceUntilIdle()
        assertEquals("sau", robot.status.value.destinationId)
        robot.reset()
        assertEquals(RobotStatus(), robot.status.value)
    }
}
