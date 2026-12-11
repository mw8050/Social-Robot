package edu.rit.campus.backend

import edu.rit.campus.backend.bridge.*
import edu.rit.campus.backend.updater.*
import edu.rit.campus.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.BeforeClass
import org.junit.AfterClass
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import kotlin.test.*

class BridgeServerTest {
    companion object {
        lateinit var root:Path
        lateinit var pairing:RobotPairing
        lateinit var other:RobotPairing
        lateinit var settings:BridgeSettings
        @JvmStatic @BeforeClass fun setup() {
            root=Files.createTempDirectory("rit-bridge-test")
            pairing=createBridgeIdentity(root.resolve("identity"),"localhost",8443,root.resolve("data"))
            other=createBridgeIdentity(root.resolve("other"),"localhost",8443,root.resolve("other-data"))
            settings=offlineJson.decodeFromString(Files.readString(root.resolve("identity/server.json")))
        }
        @JvmStatic @AfterClass fun cleanup() { if(::root.isInitialized) root.toFile().deleteRecursively() }
    }
    private fun packageValue():OfflinePackage {
        val now=Instant.now().toString()
        val place=CampusPlaceRecord("map-1","Library","WAL","",listOf("Buildings"),-77.67,43.08,"source-point","https://maps.rit.edu/details/1","1")
        return OfflinePackage(generatedAt=now,datasets=datasetIds.map {
            if(it=="places") OfflineDataset(it,"ok",now,now,sources=listOf("https://maps.rit.edu/"),records=JsonArray(listOf(offlineJson.encodeToJsonElement(place))))
            else OfflineDataset(it,"unavailable",now,sources=emptyList())
        })
    }
    private fun store():PackageStore=PackageStore(Files.createTempDirectory(root,"package")).also { it.publish(packageValue()) }
    private fun server(store:PackageStore=store()):CampusBridgeServer=CampusBridgeServer(settings,serverTls(root.resolve("identity")),port=0,store=store,
        refresh=RefreshCoordinator(store,{SourceClient { error("Offline source fixture") }})).start()
    private fun at(server:CampusBridgeServer)=pairing.copy(baseUrl="https://localhost:${server.port}")

    @Test fun pinnedHttpsChecksIdentityAndDownloadsValidatedData()=runBlocking {
        val store=store()
        server(store).use { server -> RobotConnection(at(server)).use { connection ->
            assertEquals(settings.serverId,connection.health().serverId)
            assertFalse(connection.health().agxAvailable)
            assertEquals(store.load(),parseOfflinePackage(connection.downloadPackage()))
        } }
    }
    @Test fun wrongCredentialCertificateAndServerIdentityAreRejected(): Unit =runBlocking {
        server().use { server ->
            RobotConnection(at(server).copy(accessToken="X".repeat(43))).use {
                val failure=assertFailsWith<RobotConnectionException> { it.health() };assertEquals(401,failure.status)
            }
            RobotConnection(at(server).copy(certificatePem=other.certificatePem)).use { assertFails { it.health() } }
            RobotConnection(at(server).copy(serverId=other.serverId)).use { assertFails { it.health() } }
        }
    }
    @Test fun corruptServerFileNeverReachesTheTablet()=runBlocking {
        val store=store()
        server(store).use { server ->
            Files.writeString(store.directory.resolve("campus-data.json"),"broken package")
            RobotConnection(at(server)).use { assertEquals(503,assertFailsWith<RobotConnectionException> { it.downloadPackage() }.status) }
        }
    }
    @Test fun failedPublicSourcesRetainDataAndReturnAnExplicitPartialResult()=runBlocking {
        val store=store();val old=store.load()!!
        server(store).use { server -> RobotConnection(at(server)).use { connection ->
            val job=connection.startRefresh()
            var result=job
            withTimeout(10_000) { while(result.phase=="running") { delay(30);result=connection.refreshProgress() } }
            assertEquals("partial",result.phase)
            assertEquals(job.id,result.id)
            val after=parseOfflinePackage(connection.downloadPackage()).dataset("places")
            assertEquals(old.dataset("places").records,after.records)
            assertEquals(old.dataset("places").lastSuccessAt,after.lastSuccessAt)
            assertEquals("retained",after.status)
            assertEquals(job.id,connection.startRefresh().id) // repeated taps don't trigger another crawl
        } }
    }
    @Test fun closedRefreshCannotLeaveAnUnstartableRunningJob() {
        val refresh=RefreshCoordinator(store())
        refresh.close()
        assertEquals(503,assertFailsWith<ProtocolFailure> { refresh.start() }.status)
        assertNotEquals("running",refresh.current().phase)
    }
    @Test fun shutdownBeforePublicationKeepsTheLastSavedPackage() {
        val store=store();val old=store.load()
        val entered=CountDownLatch(1)
        val blocked=CountDownLatch(1)
        val first=AtomicBoolean(true)
        val collecting=AtomicReference<Thread>()
        val refresh=RefreshCoordinator(store,{
            SourceClient {
                if(first.getAndSet(false)) {
                    collecting.set(Thread.currentThread());entered.countDown()
                    // A poorly behaved dependency can swallow an interrupt. Closing the coordinator
                    // must still prevent it from publishing a partial result after shutdown.
                    try { blocked.await() } catch(_:InterruptedException) { }
                }
                error("Offline fixture")
            }
        })
        try {
            refresh.start()
            assertTrue(entered.await(3,TimeUnit.SECONDS))
            refresh.close()
            collecting.get().join(3_000)
            assertFalse(collecting.get().isAlive)
            assertEquals("failed",refresh.current().phase)
            assertEquals(old,store.load())
        } finally { blocked.countDown();refresh.close() }
    }
    private fun raw(pair:RobotPairing,path:String,method:String="GET",body:String?=null,type:String="application/json"):Int {
        val cert=validatePairing(pair)
        val keys=KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null);setCertificateEntry("robot",cert) }
        val trust=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
        val tls=SSLContext.getInstance("TLS").apply { init(null,trust.trustManagers,null) }
        val conn=URI(pair.baseUrl+path).toURL().openConnection() as HttpsURLConnection
        conn.sslSocketFactory=tls.socketFactory;conn.requestMethod=method;conn.connectTimeout=3000;conn.readTimeout=3000
        conn.setRequestProperty("Authorization","Bearer ${pair.accessToken}")
        if(body!=null) { conn.doOutput=true;conn.setRequestProperty("Content-Type",type);conn.outputStream.use { it.write(body.toByteArray()) } }
        return try { conn.responseCode } finally { conn.disconnect() }
    }
    @Test fun methodPathBodyAndContentTypeBoundariesAreEnforced() {
        server().use { server ->
            val p=at(server)
            assertEquals(405,raw(p,"/v2/health","POST","{}"))
            assertEquals(404,raw(p,"/v2/movement"))
            assertEquals(400,raw(p,"/v2/health?token=never-in-url"))
            assertEquals(415,raw(p,"/v2/refresh","POST","{}","text/plain"))
            assertEquals(400,raw(p,"/v2/refresh","POST","not-json"))
            assertEquals(413,raw(p,"/v2/refresh","POST","x".repeat(4097)))
        }
    }
    @Test fun pairingValidationAndSetupDoNotAllowSilentIdentityReplacement() {
        assertFails { validatePairing(pairing.copy(baseUrl="http://localhost:8443")) }
        assertFails { validatePairing(pairing.copy(baseUrl="https://name:password@localhost:8443")) }
        assertFails { validatePairing(pairing.copy(baseUrl="https://localhost:8443/other")) }
        assertFails { validatePairing(pairing.copy(accessToken="short")) }
        assertFalse(pairing.toString().contains(pairing.accessToken))
        assertFails { createBridgeIdentity(root.resolve("identity"),"localhost",8443,root.resolve("data")) }
    }
    @Test fun conversationRolesAndResetAreEnforcedOverHttps():Unit=runBlocking {
        server().use { server ->
            RobotConnection(at(server)).use { tablet ->
                RobotConnection(at(server).copy(accessToken=settings.adapterToken)).use { adapter ->
                    assertEquals(401,assertFailsWith<RobotConnectionException> { tablet.adapterWork(AdapterHeartbeat(true)) }.status)
                    assertEquals(401,assertFailsWith<RobotConnectionException> { adapter.downloadPackage() }.status)
                    adapter.adapterWork(AdapterHeartbeat(true))
                    val visitor=VisitorSession(java.util.UUID.randomUUID().toString())
                    assertTrue(tablet.openSession(visitor).testMode)
                    val q=TypedQuestion(visitor.sessionId,java.util.UUID.randomUUID().toString(),"Where is dining?")
                    tablet.ask(q)
                    assertEquals(q,adapter.adapterWork(AdapterHeartbeat(true)).question)
                    adapter.adapterEvent(AdapterEvent(visitor.sessionId,1,"caption","Test caption",q.requestId))
                    adapter.adapterEvent(AdapterEvent(visitor.sessionId,2,"answer","Test response",q.requestId))
                    assertEquals(2L,adapter.adapterWork(AdapterHeartbeat(true)).lastSequence)
                    assertEquals("Test response",tablet.pollSession(visitor).turns.single().answer)
                    tablet.resetSession(visitor)
                    assertEquals(409,assertFailsWith<RobotConnectionException> { tablet.openSession(visitor) }.status)
                    assertEquals(409,assertFailsWith<RobotConnectionException> { adapter.adapterEvent(AdapterEvent(visitor.sessionId,3,"caption","Late text")) }.status)
                }
            }
        }
    }

}
