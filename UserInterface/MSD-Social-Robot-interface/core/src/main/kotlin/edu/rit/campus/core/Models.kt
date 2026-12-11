package edu.rit.campus.core

import kotlinx.serialization.Serializable
import kotlinx.coroutines.flow.StateFlow

@Serializable
enum class Section { HOME, MAP, DINING, SHUTTLES, DIRECTORY, CAMPUS_LIFE, ASSISTANT, CALENDAR }
@Serializable
data class Place(val id: String, val name: String, val code: String, val category: String, val summary: String, val keywords: List<String> = emptyList())
@Serializable
data class DiningLocation(val id: String, val name: String, val type: String, val location: String, val description: String, val sampleHours: String, val sampleOpen: Boolean, val tags: List<String>, val sourceUrl: String, val sampleMenu: List<MenuItem> = emptyList())
@Serializable
data class MenuItem(val name: String, val description: String, val category: String)
@Serializable
data class ShuttleRoute(val id: String, val name: String, val description: String, val stops: List<String>, val sampleDepartures: List<String>)
@Serializable
data class CampusResource(val id: String, val title: String, val category: String, val summary: String, val url: String)
@Serializable
data class CampusCatalog(val schemaVersion: Int = 1, val isDemo: Boolean = true, val snapshotDate: String = "2026-09-30", val places: List<Place>, val dining: List<DiningLocation>, val shuttles: List<ShuttleRoute>, val resources: List<CampusResource>)
@Serializable
data class AssistantRequest(val message: String)
@Serializable
data class AssistantReply(val text: String, val section: Section? = null, val placeId: String? = null, val isDemo: Boolean = true)
@Serializable
data class ApiError(val code: String, val message: String)
@Serializable
data class Health(val status: String = "ok", val mode: String = "demo", val schemaVersion: Int = 1)
@Serializable
enum class Connection { CONNECTED, DISCONNECTED }
@Serializable
enum class JourneyStage { IDLE, PLANNING, MOVING, ARRIVED }
@Serializable
data class RobotStatus(val connection: Connection = Connection.CONNECTED, val stage: JourneyStage = JourneyStage.IDLE, val destinationId: String? = null, val batteryPercent: Int = 81, val simulated: Boolean = true)

data class ChatMessage(val id: Long, val user: Boolean, val text: String, val reply: AssistantReply? = null)

/** A production adapter must preserve cancellation and distinguish stale data from live data. */
interface CampusRepository { suspend fun loadCatalog(): CampusCatalog }
interface AssistantService { suspend fun ask(message: String): AssistantReply }
/** No motor, CAN or safety control is exposed to the public app. */
interface RobotService {
    val status: StateFlow<RobotStatus>
    fun previewJourney(destinationId: String)
    fun cancelJourney()
    fun reset()
}

fun searchPlaces(places: List<Place>, query: String, category: String = "All"): List<Place> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter(String::isNotBlank)
    return places.filter { p ->
        (category == "All" || p.category == category) && words.all { word ->
            (listOf(p.name, p.code, p.category) + p.keywords).any { word in it.lowercase() }
        }
    }
}
