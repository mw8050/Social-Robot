package edu.rit.campus.core

/** Visitor-owned ordering, never a computed walking route or robot command. */
data class VisitStop(val placeId: String, val visited: Boolean = false)
data class VisitPlan(val stops: List<VisitStop> = emptyList()) {
    val nextPlaceId: String? get() = stops.firstOrNull { !it.visited }?.placeId
    val completedCount: Int get() = stops.count { it.visited }
    fun contains(id: String) = stops.any { it.placeId == id }
    fun add(id: String, validIds: Set<String>): VisitPlan =
        if (id !in validIds || contains(id)) this else copy(stops = stops + VisitStop(id))
    fun remove(id: String) = copy(stops = stops.filterNot { it.placeId == id })
    fun toggleVisited(id: String) = copy(stops = stops.map { if (it.placeId == id) it.copy(visited = !it.visited) else it })
    fun move(id: String, offset: Int): VisitPlan {
        val from = stops.indexOfFirst { it.placeId == id }
        val to = from + offset
        if (from < 0 || to !in stops.indices || offset !in listOf(-1, 1)) return this
        return copy(stops = stops.toMutableList().apply { add(to, removeAt(from)) })
    }
}
