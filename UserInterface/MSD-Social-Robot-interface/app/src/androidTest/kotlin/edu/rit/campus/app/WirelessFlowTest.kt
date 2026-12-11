package edu.rit.campus.app

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import edu.rit.campus.app.data.PairingStore
import edu.rit.campus.core.*
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileInputStream

/** Opt-in integration check: a local authenticated HTTPS bridge must be running and forwarded to the emulator. */
class WirelessFlowTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    @Test fun pairedSyncEncryptedStorageAndFailureRetention() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("wirelessIntegration")=="true")
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext
        val bytes=instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/rit-test-pairing.json").use {
            FileInputStream(it.fileDescriptor).readBytes()
        }
        val pair=offlineJson.decodeFromString<RobotPairing>(bytes.toString(Charsets.UTF_8))
        kotlinx.coroutines.runBlocking { RobotConnection(pair).use { it.health() } }
        val file=File(app.cacheDir,"connection-test.json")
        val pairingStore=PairingStore(app)
        app.getSharedPreferences("campus-admin",0).edit().clear().commit()
        pairingStore.save(pair)
        assertEquals(pair,pairingStore.load())
        pairingStore.clear()
        lateinit var model:OfflineCampusViewModel
        rule.activityRule.scenario.onActivity {
            model=ViewModelProvider(it)[OfflineCampusViewModel::class.java]
            model.showAdmin(true);model.unlock("482619","482619")
        }
        rule.waitUntil(20000) { !model.state.value.loading && model.state.value.adminUnlocked }
        try {
            file.writeBytes(bytes)
            rule.activityRule.scenario.onActivity { model.pairRobot(Uri.fromFile(file)) }
            rule.waitUntil(20000) { !model.state.value.syncBusy }
            assertEquals(model.state.value.syncMessage,pair.name,model.state.value.robotName)
            assertEquals(pair,pairingStore.load())
            val stored=app.getSharedPreferences("robot-pairing",0).all.values.joinToString()
            assertFalse(stored.contains(pair.accessToken))
            assertFalse(stored.contains(pair.certificatePem))
            rule.onNodeWithTag("admin-content").performScrollToNode(hasText("Download saved copy"))
            rule.onNodeWithText("Download saved copy").performClick()
            rule.waitUntil(20000) { !model.state.value.syncBusy }
            assertEquals("Campus information saved. You can disconnect from Wi-Fi.",model.state.value.syncMessage)
            val before=model.state.value.saved!!.bundle
            // A wrong credential must not overwrite a working connection or the saved campus package.
            file.writeText(offlineJson.encodeToString(pair.copy(accessToken="X".repeat(43))))
            rule.activityRule.scenario.onActivity { model.pairRobot(Uri.fromFile(file)) }
            rule.waitUntil(20000) { !model.state.value.syncBusy }
            assertEquals(pair,pairingStore.load())
            assertEquals(before,model.state.value.saved!!.bundle)
            assertTrue(model.state.value.syncMessage!!.startsWith("Could not verify"))
            rule.activityRule.scenario.onActivity { model.syncCampus(false);model.cancelSync() }
            rule.waitUntil(10000) { !model.state.value.syncBusy }
            assertEquals(before,model.state.value.saved!!.bundle)
            assertTrue(model.state.value.syncMessage!!.startsWith("Tablet sync stopped"))
            if(InstrumentationRegistry.getArguments().getString("conversationIntegration")=="true") {
                rule.activityRule.scenario.onActivity { model.showAdmin(false);model.navigate(Section.ASSISTANT) }
                rule.waitUntil(20000) { model.state.value.conversationOnline && model.state.value.conversation?.adapterConnected==true }
                rule.onNodeWithText("TEST MODE",substring=true).assertExists()
                rule.onNodeWithText("Type your question").performTextInput("Can you read my typed question?")
                rule.onNodeWithText("Send to robot").performClick()
                rule.waitUntil(20000) { model.state.value.conversation?.turns?.singleOrNull()?.state=="complete" }
                rule.onNodeWithText("Test response: your question arrived successfully.",substring=true).assertExists()
                screenshot("12-connected-assistant")
                // Caption transport remains testable although the submission hides its UI.
                rule.waitUntil(10000) { model.state.value.conversation?.caption?.startsWith("Test response:")==true }
                // No subtitle screenshot: this feature is deferred.
                instrumentation.uiAutomation.executeShellCommand("svc wifi disable").close()
                rule.waitUntil(20000) { !model.state.value.conversationOnline }
                rule.onNodeWithText("Test response: your typed question reached the robot connection.").assertDoesNotExist()
                rule.activityRule.scenario.onActivity { model.reset();model.showAdmin(true);model.unlock("482619","482619") }
                rule.waitUntil(10000) { model.state.value.adminUnlocked }
                rule.activityRule.scenario.onActivity { model.syncCampus(false) }
                rule.waitUntil(20000) { !model.state.value.syncBusy }
                assertEquals(before,model.state.value.saved!!.bundle)
                assertTrue(model.state.value.syncMessage!!.startsWith("Sync could not finish"))
                instrumentation.uiAutomation.executeShellCommand("svc wifi enable").close()
                rule.activityRule.scenario.onActivity { model.showAdmin(false);model.navigate(Section.ASSISTANT) }
                rule.waitUntil(30000) { model.state.value.conversationOnline && model.state.value.conversation?.adapterConnected==true }
                assertTrue(model.state.value.conversation!!.turns.isEmpty())
                rule.onNodeWithText("Can you read my typed question?").assertDoesNotExist()
                rule.activityRule.scenario.onActivity { model.showAdmin(true);model.unlock("482619","482619") }
                rule.waitUntil(10000) { model.state.value.adminUnlocked }
                rule.activityRule.scenario.onActivity { model.syncCampus(false) }
                rule.waitUntil(20000) { !model.state.value.syncBusy }
                assertTrue(model.state.value.syncMessage!!.startsWith("Campus information saved"))
                screenshot("14-connected-admin")
            }
            rule.activityRule.scenario.recreate()
            rule.waitUntil(20000) { model.state.value.robotName==pair.name }
            rule.activityRule.scenario.onActivity { model.forgetRobot() }
            rule.waitUntil(10000) { !model.state.value.syncBusy }
            assertNull(pairingStore.load())
            assertNull(model.state.value.robotName)
            assertEquals(before,model.state.value.saved!!.bundle)
        } finally {
            instrumentation.uiAutomation.executeShellCommand("svc wifi enable").close()
            pairingStore.clear();file.delete()
            app.getSharedPreferences("campus-admin",0).edit().clear().commit()
        }
    }
    private fun screenshot(name:String) {
        rule.waitForIdle()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300,5000)
        var bitmap=instrumentation.uiAutomation.takeScreenshot()
        repeat(4) { if(bitmap==null) { android.os.SystemClock.sleep(300);bitmap=instrumentation.uiAutomation.takeScreenshot() } }
        val captured=requireNotNull(bitmap)
        val file=File(instrumentation.targetContext.getExternalFilesDir(null),"$name.png")
        file.outputStream().use { captured.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        captured.recycle()
        instrumentation.uiAutomation.executeShellCommand("cp ${file.absolutePath} /sdcard/Download/rit-offline-$name.png").use {
            FileInputStream(it.fileDescriptor).readBytes()
        }
    }

}
