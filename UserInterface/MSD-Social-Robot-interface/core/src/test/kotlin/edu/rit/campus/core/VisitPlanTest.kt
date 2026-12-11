package edu.rit.campus.core

import kotlin.test.*

class VisitPlanTest {
    private val valid = DemoCatalog.value.places.map { it.id }.toSet()
    @Test fun duplicateAndUnknownStopsCannotEnterAVisit() {
        val plan = VisitPlan().add("sau", valid).add("sau", valid).add("unknown", valid)
        assertEquals(listOf(VisitStop("sau")), plan.stops)
    }
    @Test fun orderingAndCompletionDetermineNextStop() {
        val plan = VisitPlan().add("sau", valid).add("shed", valid).add("wallace", valid)
            .move("wallace", -1).toggleVisited("sau")
        assertEquals(listOf("sau", "wallace", "shed"), plan.stops.map { it.placeId })
        assertEquals("wallace", plan.nextPlaceId)
        assertEquals(1, plan.completedCount)
        assertEquals(plan, plan.move("sau", -1))
        assertEquals(plan, plan.move("missing", 1))
        assertEquals(plan, plan.move("shed", 1))
        assertEquals(plan, plan.move("sau", 2))
        val completed = plan.toggleVisited("wallace").toggleVisited("shed")
        assertNull(completed.nextPlaceId)
        assertEquals("sau", completed.toggleVisited("sau").nextPlaceId)
        assertEquals("shed", plan.remove("wallace").nextPlaceId)
    }
}
