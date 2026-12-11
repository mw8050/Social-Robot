package edu.rit.campus.app

import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileInputStream
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test

/** Explicit emulator recording setup. Never runs in the normal test suite. */
class RecordingSetupTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    @Test fun prepareRecording() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("prepareRecording")=="true")
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        lateinit var model:OfflineCampusViewModel
        rule.activityRule.scenario.onActivity {
            model=ViewModelProvider(it)[OfflineCampusViewModel::class.java]
        }
        rule.waitUntil(20000) { !model.state.value.loading }
        context.getSharedPreferences("campus-admin",0).edit().clear().commit()
        rule.activityRule.scenario.onActivity { model.showAdmin(true);model.unlock("482619","482619") }
        rule.waitUntil(10000) { model.state.value.adminUnlocked }
        val file=File(context.cacheDir,"recording-pairing.json")
        try {
            file.writeBytes(instrumentation.uiAutomation.executeShellCommand("cat /data/local/tmp/rit-test-pairing.json").use { FileInputStream(it.fileDescriptor).readBytes() })
            rule.activityRule.scenario.onActivity { model.pairRobot(Uri.fromFile(file)) }
            rule.waitUntil(20000) { !model.state.value.syncBusy }
            assertNotNull(model.state.value.robotName)
            rule.activityRule.scenario.onActivity { model.syncCampus(false) }
            rule.waitUntil(30000) { !model.state.value.syncBusy }
            org.junit.Assert.assertTrue(model.state.value.syncMessage.orEmpty().startsWith("Campus information saved"))
            rule.activityRule.scenario.onActivity { model.showAdmin(false);model.reset() }
        } finally { file.delete() }
    }
}
