package edu.rit.campus.core

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.time.Instant
import kotlin.test.*

class OfflineStorageTest {
    private fun bundle(time: String = "2026-10-27T16:00:00Z", name: String = "Wallace Library"): OfflinePackage {
        val place = CampusPlaceRecord("map-1",name,"WAL","",listOf("Buildings"),-77.674,43.084,"source-point","https://maps.rit.edu/details/1","1")
        return OfflinePackage(generatedAt=time,datasets=datasetIds.map { id ->
            if(id=="places") OfflineDataset(id,"ok",time,time,"2026-11-03T16:00:00Z",sources=listOf("https://maps.rit.edu/"),
                records=JsonArray(listOf(offlineJson.encodeToJsonElement(place))))
            else OfflineDataset(id,"unavailable",time,sources=emptyList())
        })
    }
    private fun bytes(value: OfflinePackage) = offlineJson.encodeToString(value).toByteArray()
    @Test fun offlineFirstStartAndRestartUseSavedData() {
        val dir=Files.createTempDirectory("rit-offline")
        try {
            val seed=bundle();val newer=bundle("2026-10-28T16:00:00Z","Updated library")
            val store=OfflineStorage(dir) { bytes(seed).inputStream() }
            assertEquals(seed,store.load().bundle)
            store.install(bytes(newer))
            val restarted=OfflineStorage(dir) { error("Saved data should not need the seed") }
            assertEquals(newer,restarted.load().bundle)
            assertEquals("Saved on this tablet",restarted.load().origin)
        } finally { dir.toFile().deleteRecursively() }
    }
    @Test fun corruptAndOlderImportsPreserveSavedData() {
        val dir=Files.createTempDirectory("rit-offline")
        try {
            val seed=bundle();val store=OfflineStorage(dir) { bytes(seed).inputStream() }
            val newer=bundle("2026-10-28T16:00:00Z")
            store.install(bytes(newer))
            assertFails { store.install("<html>error</html>".toByteArray()) }
            assertFails { store.install(bytes(seed)) }
            assertFails { store.install(bytes(newer.copy(schemaVersion=99))) }
            val removal=newer.copy(datasets=newer.datasets.map { it.copy(status="unavailable",lastSuccessAt=null,records=JsonArray(emptyList())) })
            assertFails { store.install(bytes(removal)) }
            val emptied=newer.copy(datasets=newer.datasets.map { if(it.id=="places") it.copy(records=JsonArray(emptyList())) else it })
            assertFails { store.install(bytes(emptied)) }
            assertEquals(newer,store.load().bundle)
        } finally { dir.toFile().deleteRecursively() }
    }
    @Test fun corruptActiveCopyFallsBackToBackupAndPreservesItOnRecovery() {
        val dir=Files.createTempDirectory("rit-offline")
        try {
            val seed=bundle();val store=OfflineStorage(dir) { bytes(seed).inputStream() }
            store.install(bytes(seed));store.install(bytes(bundle("2026-10-28T16:00:00Z")))
            Files.writeString(dir.resolve("campus-data.json"),"broken")
            val loaded=store.load()
            assertEquals(seed,loaded.bundle);assertEquals("Previous saved copy",loaded.origin);assertNotNull(loaded.notice)
            store.install(bytes(bundle("2026-10-29T16:00:00Z")))
            assertEquals(seed,parseOfflinePackage(Files.readAllBytes(dir.resolve("campus-data.previous.json"))))
        } finally { dir.toFile().deleteRecursively() }
    }
    @Test fun corruptionWithoutBackupUsesSeedWithVisibleNotice() {
        val dir=Files.createTempDirectory("rit-offline")
        try {
            val seed=bundle();Files.writeString(dir.resolve("campus-data.json"),"broken")
            val data=OfflineStorage(dir) { bytes(seed).inputStream() }.load()
            assertEquals(seed,data.bundle);assertNotNull(data.notice)
        } finally { dir.toFile().deleteRecursively() }
    }
    @Test fun oversizedStreamIsRejectedBeforeParsing() {
        val oversized=object:java.io.InputStream() {
            var remaining=MAX_PACKAGE_BYTES+1
            override fun read():Int=if(remaining-->0) 32 else -1
            override fun read(b:ByteArray,off:Int,len:Int):Int {
                if(remaining<=0)return -1
                val n=minOf(len,remaining);b.fill(32,off,off+n);remaining-=n;return n
            }
        }
        assertFails { readPackageBytes(oversized) }
    }
    @Test fun refreshDeadlineAndDirectoryNeverSubstituteDemoServices() {
        val p=bundle();val catalog=p.asDirectoryCatalog(emptyList())
        assertFalse(catalog.isDemo);assertEquals(listOf("map-1"),catalog.places.map { it.id })
        assertTrue(catalog.dining.isEmpty() && catalog.shuttles.isEmpty())
        assertFalse(p.dataset("places").needsRefresh(Instant.parse("2026-10-27T16:00:00Z")))
        assertTrue(p.dataset("places").needsRefresh(Instant.parse("2026-11-03T16:00:00Z")))
        assertTrue(p.dataset("events").needsRefresh(Instant.now()))
    }
}
