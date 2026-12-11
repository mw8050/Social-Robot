package edu.rit.campus.app

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import edu.rit.campus.app.data.AdminAccess
import edu.rit.campus.app.data.PairingStore
import edu.rit.campus.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID

data class OfflineAppState(
    val section: Section = Section.HOME,
    val saved: SavedCampusData? = null,
    val catalog: CampusCatalog? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val selectedPlaceId: String? = null,
    val visit: VisitPlan = VisitPlan(),
    val visitVisible: Boolean = false,
    val largeText: Boolean = false,
    val presentationMode: Boolean = false,
    val subtitleMode: Boolean = false,
    val adminVisible: Boolean = false,
    val adminConfigured: Boolean = false,
    val adminUnlocked: Boolean = false,
    val adminBusy: Boolean = false,
    val adminMessage: String? = null,
    val robotName: String? = null,
    val robotAddress: String? = null,
    val syncBusy: Boolean = false,
    val syncMessage: String? = null,
    val conversation: ConversationSnapshot? = null,
    val conversationOnline: Boolean = false,
    val conversationNotice: String? = null,
    val questionDraft: String = "",
    val sendingQuestion: Boolean = false,
    val session: Int = 0,
)

class OfflineCampusViewModel(application: Application) : AndroidViewModel(application) {
    private val store by lazy { OfflineStorage(application.filesDir.toPath().resolve("campus-data")) { application.assets.open("campus-data.json") } }
    private val admin = AdminAccess(application)
    private val pairingStore = PairingStore(application)
    private var pairing: RobotPairing? = null
    private var networkJob: Job? = null
    private var pairingGeneration = 0
    private var visitorId=UUID.randomUUID().toString()
    private var conversationInbox=ConversationInbox(visitorId)
    private var conversationJob:Job?=null
    private var questionJob:Job?=null
    private var foreground=false
    private var idleJob:Job?=null
    private val mutable = MutableStateFlow(OfflineAppState(adminConfigured = admin.configured))
    val state = mutable.asStateFlow()
    private var lastInteraction = SystemClock.elapsedRealtime()
    private var adminGeneration = 0
    init {
        reload()
        viewModelScope.launch {
            val generation=pairingGeneration
            val result=withContext(Dispatchers.IO) { runCatching { pairingStore.load() } }
            if(generation!=pairingGeneration) return@launch
            pairing=result.getOrNull()
            mutable.update { it.copy(robotName=pairing?.name,robotAddress=pairing?.baseUrl,
                syncMessage=if(result.isFailure) "Connection settings need to be paired again. Saved campus data is still available." else null) }
            updateConversationConnection()
        }
    }
    fun touch() { lastInteraction = SystemClock.elapsedRealtime() }
    fun navigate(section: Section, id: String? = null) { touch(); mutable.update { it.copy(section=section, selectedPlaceId=id, subtitleMode=false) };updateConversationConnection() }
    fun selectPlace(id: String) { touch(); mutable.update { it.copy(selectedPlaceId=id) } }
    fun toggleLargeText() { touch(); mutable.update { it.copy(largeText=!it.largeText) } }
    fun showVisit(show: Boolean) { touch(); mutable.update { it.copy(visitVisible=show) } }
    fun showSubtitles(show: Boolean) { touch(); mutable.update { it.copy(subtitleMode=show) };updateConversationConnection() }
    fun savePlace(id: String) { touch(); mutable.update { it.copy(visit=it.visit.add(id,it.catalog?.places.orEmpty().map { p -> p.id }.toSet())) } }
    fun removeStop(id: String) { touch(); mutable.update { it.copy(visit=it.visit.remove(id)) } }
    fun toggleVisited(id: String) { touch(); mutable.update { it.copy(visit=it.visit.toggleVisited(id)) } }
    fun moveStop(id: String, offset: Int) { touch(); mutable.update { it.copy(visit=it.visit.move(id,offset)) } }
    fun starterVisit() {
        val names = listOf("Student Alumni Union", "Student Hall for Exploration and Development (SHED)", "Wallace Library")
        names.forEach { name -> state.value.catalog?.places?.firstOrNull { it.name == name }?.let { savePlace(it.id) } }
    }
    fun reset() {
        clearConversation()
        adminGeneration++; touch()
        mutable.update { OfflineAppState(saved=it.saved,catalog=it.catalog,loading=it.loading,error=it.error,
            largeText=it.largeText,presentationMode=it.presentationMode,adminConfigured=admin.configured,
            robotName=it.robotName,robotAddress=it.robotAddress,syncBusy=it.syncBusy,syncMessage=it.syncMessage,session=it.session+1) }
    }
    fun showAdmin(show: Boolean) { touch();setAdminVisible(show) }
    private fun setAdminVisible(show:Boolean) {
        adminGeneration++
        mutable.update { it.copy(adminVisible=show,adminUnlocked=false,adminBusy=false,adminMessage=null,adminConfigured=admin.configured) }
    }
    fun presentation(enabled: Boolean) { if (state.value.adminUnlocked) { touch(); mutable.update { it.copy(presentationMode=enabled) } } }
    fun unlock(pin: String, confirmation: String) {
        if (!state.value.adminVisible || state.value.adminBusy) return
        touch(); val generation = adminGeneration
        mutable.update { it.copy(adminBusy=true,adminMessage=null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                if (!admin.configured) { require(pin == confirmation) { "The PINs do not match." }; admin.setInitialPin(pin); true }
                else admin.unlock(pin)
            } }
            if (generation != adminGeneration) return@launch
            mutable.update { it.copy(adminBusy=false,adminConfigured=admin.configured,adminUnlocked=result.getOrDefault(false),
                adminMessage=if(result.getOrDefault(false)) null else result.exceptionOrNull()?.message ?: "That PIN did not match.") }
        }
    }
    private suspend fun apply(saved: SavedCampusData) {
        val catalog=withContext(Dispatchers.Default) {
        val resources = DemoCatalog.value.resources.map {
            if (it.id == "events") it.copy(summary="Browse saved campus events in Calendar, or visit RIT’s events website.") else it
        }
        saved.bundle.asDirectoryCatalog(resources)
        }
        val valid=catalog.places.map { it.id }.toSet()
        mutable.update { it.copy(saved=saved,catalog=catalog,loading=false,error=null,
            selectedPlaceId=it.selectedPlaceId?.takeIf { id -> id in valid },visit=it.visit.copy(stops=it.visit.stops.filter { stop -> stop.placeId in valid })) }
    }
    fun reload() { viewModelScope.launch {
        try { apply(withContext(Dispatchers.IO) { store.load() }) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { mutable.update { it.copy(loading=false,error="Campus information could not load. Please retry or contact the project team.") } }
    } }
    fun importPackage(uri: Uri) {
        if (!state.value.adminUnlocked || state.value.adminBusy || state.value.syncBusy) return
        touch(); val generation=adminGeneration
        mutable.update { it.copy(adminBusy=true,adminMessage="Checking the update…") }
        viewModelScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use(::readPackageBytes)
                        ?: error("The selected file could not be opened.")
                    store.install(bytes)
                }
                apply(saved)
                if (generation==adminGeneration) mutable.update { it.copy(adminBusy=false,adminMessage="Update saved. Campus information is available offline.") }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (generation==adminGeneration) mutable.update { it.copy(adminBusy=false,adminMessage="The update was not accepted. Choose a valid, newer campus-data.json file. Your saved information is unchanged.") }
            }
        }
    }
    fun pairRobot(uri: Uri) {
        if(!state.value.adminUnlocked || state.value.adminBusy || networkJob?.isActive==true)return
        touch();pairingGeneration++;mutable.update { it.copy(syncBusy=true,syncMessage="Checking the robot connection…") }
        networkJob=viewModelScope.launch {
            try {
                val candidate=withContext(Dispatchers.IO) {
                    val bytes=getApplication<Application>().contentResolver.openInputStream(uri)?.use { readBoundedBytes(it,32_768) } ?: error("Missing file")
                    require(bytes.size<=32_768)
                    offlineJson.decodeFromString<RobotPairing>(bytes.toString(Charsets.UTF_8)).also(::validatePairing)
                }
                withRobotConnection(candidate) { it.health() }
                ensureActive()
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) { pairingStore.save(candidate) }
                    clearConversation()
                    pairing=candidate
                    mutable.update { it.copy(robotName=candidate.name,robotAddress=candidate.baseUrl,syncMessage="Robot connection saved. You can now sync campus information.") }
                    updateConversationConnection()
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { mutable.update { it.copy(syncMessage="Could not verify the connection. Check the tablet’s Wi-Fi and choose the robot’s connection file. Your previous settings are unchanged.") } }
            finally { mutable.update { it.copy(syncBusy=false) } }
        }
    }
    fun syncCampus(refreshSources: Boolean) {
        if(!state.value.adminUnlocked || state.value.adminBusy || networkJob?.isActive==true)return
        val connection=pairing ?: return
        touch();mutable.update { it.copy(syncBusy=true,syncMessage="Connecting to the robot…") }
        networkJob=viewModelScope.launch {
            var installed=false
            try {
                withTimeout(20*60_000L) {
                    withRobotConnection(connection) { robot ->
                        robot.health()
                        var partial=false
                        if(refreshSources) {
                            val started=robot.startRefresh()
                            var progress=started
                            while(progress.phase=="running") {
                                mutable.update { it.copy(syncMessage=progress.message) }
                                delay(1200)
                                progress=robot.refreshProgress()
                                require(progress.id==started.id) { "Robot update restarted" }
                            }
                            check(progress.phase in setOf("ready","partial"))
                            partial=progress.phase=="partial"
                        }
                        mutable.update { it.copy(syncMessage="Saving campus information on this tablet…") }
                        val bytes=robot.downloadPackage()
                        ensureActive()
                        // Once atomic installation starts, finish updating disk and UI together even if Stop is tapped.
                        withContext(NonCancellable) {
                            apply(withContext(Dispatchers.IO) { store.install(bytes) })
                            installed=true
                            mutable.update { it.copy(syncMessage=if(partial) "Synced with source warnings. Some previous information was kept; review the dates below." else "Campus information saved. You can disconnect from Wi-Fi.") }
                        }
                    }
                }
            } catch(e:TimeoutCancellationException) { if(!installed)mutable.update { it.copy(syncMessage="The update took too long. Your saved information is unchanged; the robot may still finish collecting.") } }
            catch(e:CancellationException) { throw e }
            catch(_:Exception) { if(!installed)mutable.update { it.copy(syncMessage="Sync could not finish. Check the robot connection and try again. Your saved campus information is unchanged.") } }
            finally { mutable.update { it.copy(syncBusy=false) } }
        }
    }
    fun cancelSync() {
        if(!state.value.adminUnlocked)return
        networkJob?.cancel();mutable.update { it.copy(syncMessage="Tablet sync stopped. A collection already started on the robot may continue.") };touch()
    }
    fun forgetRobot() {
        if(!state.value.adminUnlocked || state.value.adminBusy || networkJob?.isActive==true)return
        touch();pairingGeneration++
        mutable.update { it.copy(syncBusy=true) }
        networkJob=viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) { pairingStore.clear() }
                    clearConversation()
                    pairing=null
                    mutable.update { it.copy(robotName=null,robotAddress=null,syncMessage="Robot connection removed. Saved campus information stays on the tablet.") }
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { mutable.update { it.copy(syncMessage="Could not remove the connection. Try again.") } }
            finally { mutable.update { it.copy(syncBusy=false) } }
        }
    }
    fun foreground(active:Boolean) {
        foreground=active;updateConversationConnection()
        idleJob?.cancel();idleJob=null
        if(active)idleJob=viewModelScope.launch {
            while(isActive) {
                val idle=SystemClock.elapsedRealtime()-lastInteraction
                // An automatic Admin lock is not visitor interaction and must not extend the visitor timeout.
                if(state.value.adminVisible && idle>120_000)setAdminVisible(false)
                if(!state.value.presentationMode && idle>300_000)reset()
                delay(1000)
            }
        }
    }
    fun questionDraft(text:String) { touch();mutable.update { it.copy(questionDraft=text.take(500)) } }
    private fun clearConversation() {
        val old=visitorId;val connection=pairing
        conversationJob?.cancel();conversationJob=null;questionJob?.cancel();questionJob=null
        visitorId=UUID.randomUUID().toString()
        conversationInbox=ConversationInbox(visitorId)
        mutable.update { it.copy(conversation=null,conversationOnline=false,questionDraft="",sendingQuestion=false,conversationNotice=null) }
        if(connection!=null)viewModelScope.launch {
            try { withTimeout(3000) { withRobotConnection(connection) { it.resetSession(VisitorSession(old)) } } }
            catch(_:Exception) { /* Local reset is immediate; the server also expires abandoned sessions. */ }
        }
    }
    private fun updateConversationConnection() {
        val active=foreground && (state.value.section==Section.ASSISTANT || state.value.subtitleMode)
        if(!active || pairing==null) {
            conversationJob?.cancel();conversationJob=null
            mutable.update { it.copy(conversationOnline=false) };return
        }
        if(conversationJob?.isActive==true)return
        val connection=pairing!!
        conversationJob=viewModelScope.launch {
            try { withRobotConnection(connection) { robot ->
                var opened=false
                while(isActive) {
                    val id=visitorId
                    try {
                        val value=if(opened)robot.pollSession(VisitorSession(id)) else robot.openSession(VisitorSession(id))
                        require(value.sessionId==id)
                        if(visitorId==id)acceptConversation(value)
                        opened=true
                        delay(750)
                    } catch(e:CancellationException) { throw e }
                    catch(e:Exception) {
                        if(visitorId==id) {
                            if(e is RobotConnectionException && e.status==409) {
                                visitorId=UUID.randomUUID().toString();conversationInbox=ConversationInbox(visitorId);opened=false
                                mutable.update { it.copy(conversation=null,conversationOnline=false,conversationNotice="The previous conversation ended. You can start a new question.") }
                            } else mutable.update { it.copy(conversationOnline=false) }
                        }
                        delay(2500)
                    }
                }
            } } catch(e:CancellationException) { throw e }
            catch(_:Exception) {
                mutable.update { it.copy(conversationOnline=false,conversationNotice="The saved robot connection could not open. Ask the project team to check pairing in Admin.") }
            }
        }
    }
    private fun acceptConversation(value:ConversationSnapshot) {
        val visible=conversationInbox.accept(value) ?: return
        mutable.update { it.copy(conversation=visible,conversationOnline=true) }
    }
    fun sendQuestion() {
        val current=state.value
        if(!current.conversationOnline || current.conversation?.adapterConnected!=true || current.sendingQuestion || current.conversation.turns.any { it.state in setOf("queued","thinking") })return
        val submittedDraft=current.questionDraft
        val text=submittedDraft.trim()
        if(!validRobotText(text,500))return
        val connection=pairing ?: return
        val id=visitorId
        touch();mutable.update { it.copy(sendingQuestion=true,conversationNotice=null) }
        questionJob=viewModelScope.launch {
            try {
                val result=withRobotConnection(connection) { it.ask(TypedQuestion(id,UUID.randomUUID().toString(),text)) }
                if(visitorId==id) { acceptConversation(result);mutable.update { if(it.questionDraft==submittedDraft)it.copy(questionDraft="") else it } }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { if(visitorId==id)mutable.update { it.copy(conversationNotice="Could not confirm that question. Check the conversation before trying again; the robot may already be responding.") } }
            finally { if(visitorId==id)mutable.update { it.copy(sendingQuestion=false) } }
        }
    }

}
