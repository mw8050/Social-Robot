package edu.rit.campus.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray

/** Independent of the v1 demonstration catalog. Never pass this to the old sample-data UI. */
@Serializable
data class OfflinePackage(
    val schemaVersion: Int = 2,
    val generatedAt: String,
    val timezone: String = "America/New_York",
    val datasets: List<OfflineDataset>,
)

/** lastSuccessAt is retrieval/validation time, NOT proof that the publisher's information is current. */
@Serializable
data class OfflineDataset(
    val id: String,
    val status: String, // ok, partial, retained, unavailable
    val attemptedAt: String,
    val lastSuccessAt: String? = null,
    val refreshAfter: String? = null,
    val coverageStart: String? = null,
    val coverageEnd: String? = null,
    val sources: List<String>,
    val warnings: List<String> = emptyList(),
    val records: JsonArray = JsonArray(emptyList()),
)

@Serializable
data class CampusPlaceRecord(
    val id: String, val name: String, val abbreviation: String = "", val buildingNumber: String = "",
    val categories: List<String>, val longitude: Double, val latitude: Double,
    val positionKind: String, // source point or bounding-box center; never an entrance or navigation target
    val sourceUrl: String, val mapObjectId: String,
)
@Serializable
data class PublishedDiningLocation(
    val id: String, val name: String, val sourceUrl: String, val legacyId: String,
    val locationDescription: String = "", val mapObjectId: String? = null,
    val menuUrl: String? = null,
)
@Serializable
data class PublishedHours(
    val id: String, val locationId: String, val date: String, val scheduleName: String?,
    val availability: String, // published, closed, unknown (no active schedule)
    val periods: List<OpeningPeriod>, val visitingChefs: List<VisitingChef> = emptyList(), val sourceUrl: String,
    val sourceStatus: String = "", // e.g. regular/exception/closed, as published
)
@Serializable data class OpeningPeriod(val open: String, val close: String, val closeDayOffset: Int, val label: String? = null)
@Serializable data class VisitingChef(val name: String, val description: String, val start: String, val end: String)
@Serializable data class MenuCoverage(val id: String, val locationId: String, val sourceUrl: String, val menuUrl: String?, val availability: String, val note: String)

@Serializable
data class PublishedShuttle(
    val id: String, val name: String, val sourceUrl: String, val publishedTerm: String,
    val serviceGroup: String, val serviceDescription: String, val stops: List<String>,
    val trips: List<List<StopTime?>>,
    val dateRule: String = "Check published service exceptions; term heading does not specify exact operating dates.",
)
@Serializable data class StopTime(val time: String, val dayOffset: Int)
@Serializable data class ShuttleNotice(val id: String, val text: String, val dates: List<String>, val state: String, val sourceUrl: String)
@Serializable
data class CampusEvent(
    val id: String, val title: String, val startDate: String, val endDate: String,
    val timeDescription: String, val location: String, val audience: String,
    val summary: String, val sourceUrl: String, val calendarUrl: String? = null,
)
@Serializable
data class AcademicDate(val id: String, val term: String, val dates: List<String>, val description: String, val sourceDateText: String, val sourceUrl: String)
