package edu.rit.campus.core

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class BundledCampusRepository(private val delayMillis: Long = 250) : CampusRepository {
    override suspend fun loadCatalog(): CampusCatalog { delay(delayMillis); return DemoCatalog.value }
}

/** Deterministic demo responder. No network, credentials, LLM, or robot commands. */
class DemoAssistant(private val delayMillis: Long = 650) : AssistantService {
    override suspend fun ask(message: String): AssistantReply {
        require(message.isNotBlank()) { "Type a question first." }
        require(message.length <= 500) { "Please keep your question under 500 characters." }
        delay(delayMillis)
        val q = message.lowercase()
        val tokens = q.split(Regex("[^a-z0-9]+"))
        fun mentions(vararg terms: String) = terms.any { it in tokens }
        val place = DemoCatalog.value.places.firstOrNull { p ->
            p.name.lowercase() in q || p.code.lowercase() in tokens || p.keywords.any { it in tokens && it !in listOf("food", "coffee", "study") }
        }
        return when {
            mentions("emergency", "injured", "danger", "fire") -> AssistantReply("This demo cannot contact emergency services. If you need urgent help, contact emergency services directly or ask a nearby staff member.")
            mentions("coffee", "food", "dining", "eat", "breakfast", "lunch", "dinner", "hungry") -> AssistantReply("Artesano and Beanz are two places to explore for coffee. Open Dining to browse options. Hours and open/closed labels in this demo are sample data; check RIT Dining before making plans.", Section.DINING)
            mentions("bus", "shuttle", "shuttles", "transportation") -> AssistantReply("Open Shuttles to preview route and stop information. The demo routes and departures are illustrative. Use the official RIT transportation link for actual service.", Section.SHUTTLES)
            place != null -> AssistantReply("${place.name} is listed as ${place.code} on the campus map. ${place.summary} I can open its map entry for you.", Section.MAP, place.id)
            mentions("map", "directions", "building", "buildings") -> AssistantReply("The Campus Map includes a saved official RIT map. Search for a building by name or abbreviation. This demo does not determine your current location or provide walking directions.", Section.MAP)
            mentions("events", "clubs", "club", "activities") -> AssistantReply("Campus Life has official links for events, student activities and visiting RIT.", Section.CAMPUS_LIFE)
            mentions("directory", "department", "departments") -> AssistantReply("The demo directory contains six campus destinations. Search by name, abbreviation or a term such as library or computing.", Section.DIRECTORY)
            mentions("hello", "hi", "help") -> AssistantReply("Welcome to RIT! Try asking where the library is, where to get coffee, or how to find shuttle information.")
            else -> AssistantReply("I'm a scripted demo assistant for campus places, dining and shuttles. Try “Where is the library?” or use the six sections to explore. A live AI service will be connected later.")
        }
    }
}

/** Pure simulation. Cancellation stops timers; a disconnected state never resumes an old journey. */
class DemoRobot(private val scope: CoroutineScope, private val validPlaces: Set<String> = DemoCatalog.value.places.map { it.id }.toSet()) : RobotService {
    private val mutableStatus = MutableStateFlow(RobotStatus())
    override val status: StateFlow<RobotStatus> = mutableStatus.asStateFlow()
    private var journey: Job? = null
    override fun previewJourney(destinationId: String) {
        require(destinationId in validPlaces) { "Unknown destination" }
        check(status.value.connection == Connection.CONNECTED) { "Demo robot is disconnected" }
        journey?.cancel()
        mutableStatus.value = RobotStatus(stage = JourneyStage.PLANNING, destinationId = destinationId)
        journey = scope.launch {
            delay(1600)
            mutableStatus.update { it.copy(stage = JourneyStage.MOVING) }
            delay(4000)
            mutableStatus.update { it.copy(stage = JourneyStage.ARRIVED) }
        }
    }
    override fun cancelJourney() {
        journey?.cancel(); journey = null
        mutableStatus.update { it.copy(stage = JourneyStage.IDLE, destinationId = null) }
    }
    fun setConnected(connected: Boolean) {
        cancelJourney()
        mutableStatus.value = RobotStatus(connection = if (connected) Connection.CONNECTED else Connection.DISCONNECTED)
    }
    override fun reset() { cancelJourney(); mutableStatus.value = RobotStatus() }
}
