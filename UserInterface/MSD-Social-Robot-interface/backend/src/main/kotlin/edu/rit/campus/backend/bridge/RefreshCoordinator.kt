package edu.rit.campus.backend.bridge

import edu.rit.campus.backend.updater.*
import edu.rit.campus.core.*
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/** The network request only starts a job; a separate worker owns collection and publication. */
class RefreshCoordinator(private val store: PackageStore, private val clientFactory: (Instant)->SourceClient = { now ->
    PublicSourceClient(store.directory.resolve("recordings").resolve(now.toString().replace(':','-')))
}, private val minimumIntervalSeconds: Long = 120) : AutoCloseable {
    private val worker = Executors.newSingleThreadExecutor()
    private val status = AtomicReference(RefreshProgress())
    private var lastStarted = Instant.EPOCH
    private var closed = false
    fun current(): RefreshProgress = status.get()
    @Synchronized fun start(): RefreshProgress {
        if(closed)throw ProtocolFailure(503,"service_stopping")
        if(status.get().phase=="running") return status.get()
        val now = Instant.now()
        if(now.isBefore(lastStarted.plusSeconds(minimumIntervalSeconds))) return status.get()
        lastStarted=now
        val beginning=RefreshProgress(UUID.randomUUID().toString(),"running","Checking published campus sources…",now.toString())
        status.set(beginning)
        worker.submit {
            try {
                store.locked {
                    val old=store.load()
                    val result=updatePackage(clientFactory(now),old,now,progress={ message -> updateRunning { it.copy(message=message.take(220)) } })
                    // Closing before this commit prevents publication. Once an atomic save starts,
                    // finish it and its status together, so shutdown cannot report an unsaved result.
                    synchronized(this@RefreshCoordinator) {
                        if(closed || Thread.currentThread().isInterrupted)throw InterruptedException("Refresh stopped")
                        store.publish(result)
                        val partial=result.datasets.any { it.id!="menus" && it.status!="ok" }
                        updateRunning { it.copy(phase=if(partial) "partial" else "ready",
                            message=if(partial) "Update saved; some sources could not refresh." else "Campus update is ready.",completedAt=Instant.now().toString()) }
                    }
                }
            } catch (failure: Exception) {
                if(failure is InterruptedException)Thread.currentThread().interrupt()
                failRunning()
            }
        }
        return beginning
    }
    private fun updateRunning(change:(RefreshProgress)->RefreshProgress) {
        status.updateAndGet { if(it.phase=="running")change(it) else it }
    }
    private fun failRunning()=updateRunning { it.copy(phase="failed",message="The update did not complete. The tablet can keep using its saved information.",completedAt=Instant.now().toString()) }
    @Synchronized override fun close() {
        closed=true
        worker.shutdownNow()
        failRunning() // Covers a submitted task cancelled before its worker begins executing.
    }
}
