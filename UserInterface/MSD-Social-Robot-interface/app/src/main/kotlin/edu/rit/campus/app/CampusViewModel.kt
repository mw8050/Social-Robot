package edu.rit.campus.app

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import edu.rit.campus.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class AppState(
    val section: Section = Section.HOME,
    val catalog: CampusCatalog? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val selectedPlaceId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val thinking: Boolean = false,
    val largeText: Boolean = false,
    val session: Int = 0,
    val demoControls: Boolean = false,
    val visit: VisitPlan = VisitPlan(),
    val visitVisible: Boolean = false,
    val presentationMode: Boolean = false,
)
class CampusViewModel(
    private val campus: CampusRepository = BundledCampusRepository(),
    private val assistant: AssistantService = DemoAssistant(),
) : ViewModel() {
    private val mutable = MutableStateFlow(AppState())
    val state = mutable.asStateFlow()
    val robot = DemoRobot(viewModelScope)
    private var request: Job? = null
    private var load: Job? = null
    private var nextMessage = 0L
    private var lastInteraction = SystemClock.elapsedRealtime()
    init {
        reload()
        viewModelScope.launch {
            while (isActive) {
                delay(1000)
                if (!state.value.presentationMode && SystemClock.elapsedRealtime() - lastInteraction > 300_000) reset()
            }
        }
    }
    fun touch() { lastInteraction = SystemClock.elapsedRealtime() }
    fun navigate(section: Section, placeId: String? = null) {
        touch(); mutable.update { it.copy(section = section, selectedPlaceId = placeId) }
    }
    fun selectPlace(id: String) { touch(); mutable.update { it.copy(selectedPlaceId = id) } }
    fun toggleLargeText() { touch(); mutable.update { it.copy(largeText = !it.largeText) } }
    fun showControls(show: Boolean) { touch(); mutable.update { it.copy(demoControls = show) } }
    fun setPresentationMode(enabled: Boolean) { touch(); mutable.update { it.copy(presentationMode = enabled) } }
    fun showVisit(show: Boolean) { touch(); mutable.update { it.copy(visitVisible = show) } }
    fun savePlace(id: String) {
        touch(); mutable.update { it.copy(visit = it.visit.add(id, it.catalog?.places?.map { p -> p.id }?.toSet() ?: emptySet())) }
    }
    fun removeStop(id: String) { touch(); mutable.update { it.copy(visit = it.visit.remove(id)) } }
    fun toggleVisited(id: String) { touch(); mutable.update { it.copy(visit = it.visit.toggleVisited(id)) } }
    fun moveStop(id: String, offset: Int) { touch(); mutable.update { it.copy(visit = it.visit.move(id, offset)) } }
    fun addStarterVisit() { listOf("sau", "shed", "wallace").forEach(::savePlace) }
    fun clearChat() { request?.cancel(); mutable.update { it.copy(messages = emptyList(), thinking = false, error = null) }; touch() }
    fun reset() {
        request?.cancel(); robot.reset(); touch()
        mutable.update { AppState(catalog = it.catalog, loading = it.loading, largeText = it.largeText, presentationMode = it.presentationMode, session = it.session + 1) }
    }
    fun reload() {
        load?.cancel()
        load = viewModelScope.launch {
            mutable.update { it.copy(loading = true, error = null) }
            try { val catalog = campus.loadCatalog(); mutable.update { it.copy(catalog = catalog, loading = false) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.update { it.copy(loading = false, error = "Campus information couldn't load. Please try again.") } }
        }
    }
    fun ask(raw: String) {
        val text = raw.trim()
        if (text.isBlank() || text.length > 500 || state.value.thinking) return
        touch()
        mutable.update { it.copy(section = Section.ASSISTANT, messages = (it.messages + ChatMessage(++nextMessage, true, text)).takeLast(30), thinking = true, error = null) }
        request = viewModelScope.launch {
            try {
                val reply = assistant.ask(text)
                mutable.update { it.copy(messages = (it.messages + ChatMessage(++nextMessage, false, reply.text, reply)).takeLast(30), thinking = false) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.update { it.copy(thinking = false, error = "The assistant couldn't answer. You can still use Map, Dining and the other sections.") } }
        }
    }
    fun cancelAnswer() { request?.cancel(); mutable.update { it.copy(thinking = false) }; touch() }
}
