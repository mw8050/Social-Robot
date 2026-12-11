package edu.rit.campus.app

import android.graphics.Bitmap
import android.net.Uri
import edu.rit.campus.core.*
import kotlinx.serialization.encodeToString
import java.time.Instant
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Version 0.3 public-data flows. The historical scripted-demo checks are in the Stage 1 source archive. */
class DemoFlowTest {
    @get:Rule val rule=createAndroidComposeRule<MainActivity>()
    private fun ready() { rule.waitUntil(20000) { rule.onAllNodesWithText("Welcome to RIT.").fetchSemanticsNodes().isNotEmpty() } }
    private fun nav(text:String) { rule.onAllNodesWithText(text).onLast().performScrollTo().performClick() }
    private fun shot(name:String) {
        rule.waitForIdle()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.waitForIdle(300,5000)
        android.os.SystemClock.sleep(500)
        var captured=instrumentation.uiAutomation.takeScreenshot()
        repeat(4) { if(captured==null) { android.os.SystemClock.sleep(300);captured=instrumentation.uiAutomation.takeScreenshot() } }
        val bitmap=requireNotNull(captured) { "Emulator did not return a screenshot" }
        val file=File(instrumentation.targetContext.getExternalFilesDir(null),"$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) };bitmap.recycle()
        instrumentation.uiAutomation.executeShellCommand("cp ${file.absolutePath} /sdcard/Download/rit-offline-$name.png").use { descriptor -> java.io.FileInputStream(descriptor.fileDescriptor).readBytes() }
    }
    @Test fun welcomeIncludesCalendarAndAccessibleModes() {
        ready()
        listOf("Campus Map","Dining","Shuttles","Directory","Campus Life","Calendar").forEach { rule.onAllNodesWithText(it).onFirst().assertExists() }
        rule.onNodeWithContentDescription("Admin").assertExists()
        rule.onNodeWithText("Subtitles").assertDoesNotExist()
        shot("01-home")
        nav("Assistant")
        rule.onNodeWithText("Type your question").assertExists()
        rule.onNodeWithText("Send to robot · not connected").assertIsNotEnabled()
    }
    @Test fun realDirectorySearchLeadsToSavedMapWithoutMovementControls() {
        ready();nav("Directory")
        rule.onNodeWithText("Name, abbreviation or keyword").performTextInput("GOL")
        rule.onNodeWithText("Golisano Hall").assertExists()
        rule.onNodeWithText("Name, abbreviation or keyword").performImeAction()
        shot("04-directory")
        rule.onAllNodesWithText("View map and details").onFirst().performScrollTo().performClick()
        rule.waitUntil(20000) { rule.onAllNodesWithContentDescription("Official RIT parking and campus map with labeled buildings. Search the adjacent list for accessible building details.",useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Preview robot trip").assertDoesNotExist()
        shot("02-map")
    }
    @Test fun diningUsesPublishedHoursAndDoesNotInventMenus() {
        ready();nav("Dining")
        rule.onNodeWithText("Artesano Bakery & Café").assertExists()
        rule.onNodeWithText("Find a dining location").performTextInput("Bytes")
        rule.onNodeWithText("Find a dining location").performImeAction()
        rule.onAllNodesWithText("Bytes").onLast().assertExists()
        rule.onNodeWithText("Full menus are not saved yet. Hours and visiting-chef information come from RIT’s published schedule.").assertExists()
        rule.onNodeWithText("Iced latte").assertDoesNotExist()
        shot("03-dining")
    }
    @Test fun calendarHasEventsAndAcademicDates() {
        ready();nav("Calendar")
        rule.onNodeWithText("Campus events").assertExists()
        rule.onNodeWithText("Public events only").assertExists()
        shot("05-calendar")
        rule.onNodeWithText("Academic dates").performClick()
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val bundle=offlineJson.decodeFromString<OfflinePackage>(context.assets.open("campus-data.json").bufferedReader().use { it.readText() })
        val today=java.time.LocalDate.now(java.time.ZoneId.of("America/New_York")).toString()
        val upcoming=offlineRecords<AcademicDate>(bundle.dataset("academic_calendar")).filter { it.dates.last()>=today }.minByOrNull { it.dates.first() }
        rule.onNodeWithText("Search calendar").performTextInput(upcoming?.description ?: "No upcoming entry")
        rule.onNodeWithText("Search calendar").performImeAction()
        if(upcoming!=null) rule.onAllNodesWithText(upcoming.description,substring=true).onFirst().assertExists()
        else rule.onNodeWithText("No matching upcoming dates").assertExists()
    }
    @Test fun weekendRouteShowsRealStopsAndScheduledTimes() {
        ready();nav("Shuttles")
        rule.onNodeWithText("Weekends").performClick()
        rule.onAllNodesWithText("South Town Plaza",substring=true).onFirst().assertExists()
        rule.onNodeWithText("Example retail stop").assertDoesNotExist()
        shot("06-shuttles")
    }
    @Test fun typedQuestionResetWorksWithoutAGX() {
        ready();nav("Assistant")
        rule.onNodeWithText("Type your question").performTextInput("Where is the library?")
        rule.activityRule.scenario.onActivity { ViewModelProvider(it)[OfflineCampusViewModel::class.java].reset() }
        nav("Assistant")
        rule.onNodeWithText("Where is the library?").assertDoesNotExist()
        shot("08-assistant")
    }
    @Test fun visitorChecklistUsesPublishedPlacesAndResets() {
        ready();rule.onNodeWithText("My Visit (0)").performClick()
        rule.onNodeWithText("Add a starter visit").performClick()
        rule.onNodeWithText("0 of 3 visited").assertExists()
        rule.onNodeWithContentDescription("Mark Student Alumni Union visited").performClick()
        rule.onNodeWithText("1 of 3 visited").assertExists()
        shot("09-visit")
        rule.onNodeWithText("Close visit").performClick()
        rule.onNodeWithContentDescription("Start a new visitor session").performClick()
        rule.onNodeWithText("Start fresh").performClick()
        rule.onNodeWithText("My Visit (0)").assertExists()
    }
    @Test fun adminRequiresPinAndRelocksAfterClosing() {
        ready()
        rule.activityRule.scenario.onActivity { it.getSharedPreferences("campus-admin",0).edit().clear().commit() }
        rule.onNodeWithContentDescription("Admin").performClick()
        rule.onNodeWithText("Import campus update").assertDoesNotExist()
        rule.onNodeWithText("New PIN (6–12 digits)").performTextInput("482619")
        rule.onNodeWithText("Confirm PIN").performTextInput("482619")
        rule.onNodeWithText("Save PIN").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithTag("admin-content").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("admin-content").performScrollToNode(hasText("Import campus update"))
        rule.onNodeWithText("Import campus update").assertIsEnabled()
        shot("10-admin")
        rule.onNodeWithText("Close admin").performClick()
        rule.onNodeWithContentDescription("Admin").performClick()
        rule.onNodeWithText("Admin PIN").assertExists()
        rule.onNodeWithText("Import campus update").assertDoesNotExist()
        rule.onNodeWithText("Close admin").performClick()
        rule.activityRule.scenario.onActivity { it.getSharedPreferences("campus-admin",0).edit().clear().commit() }
    }
    @Test fun validFileImportPersistsAndInvalidFilePreservesIt() {
        ready()
        val app=InstrumentationRegistry.getInstrumentation().targetContext
        app.getSharedPreferences("campus-admin",0).edit().clear().commit()
        lateinit var model:OfflineCampusViewModel
        rule.activityRule.scenario.onActivity {
            model=ViewModelProvider(it)[OfflineCampusViewModel::class.java]
            model.showAdmin(true);model.unlock("482619","482619")
        }
        rule.waitUntil(10000) { model.state.value.adminUnlocked }
        val current=model.state.value.saved!!.bundle
        val updated=current.copy(generatedAt=Instant.parse(current.generatedAt).plusSeconds(1).toString())
        val good=File(app.cacheDir,"test-campus-data.json").apply { writeText(offlineJson.encodeToString(updated)) }
        rule.activityRule.scenario.onActivity { model.importPackage(Uri.fromFile(good)) }
        rule.waitUntil(10000) { !model.state.value.adminBusy }
        org.junit.Assert.assertEquals("Saved on this tablet",model.state.value.saved!!.origin)
        val reopened=OfflineStorage(app.filesDir.toPath().resolve("campus-data")) { error("Must use saved file") }
        org.junit.Assert.assertEquals(updated,reopened.load().bundle)
        val bad=File(app.cacheDir,"bad-campus-data.json").apply { writeText("not a campus package") }
        rule.activityRule.scenario.onActivity { model.importPackage(Uri.fromFile(bad)) }
        rule.waitUntil(10000) { !model.state.value.adminBusy }
        org.junit.Assert.assertEquals(updated,reopened.load().bundle)
        rule.onNodeWithText("The update was not accepted. Choose a valid, newer campus-data.json file. Your saved information is unchanged.").assertExists()
        rule.onNodeWithText("Close admin").performClick()
        app.getSharedPreferences("campus-admin",0).edit().clear().commit()
        good.delete();bad.delete()
    }
    @Test fun largeTextAndOfflineRestartRemainUsable() {
        ready();rule.onNodeWithContentDescription("Use larger text").performClick();nav("Campus Life")
        rule.onNodeWithText("Your first visit").assertExists();shot("11-large-text")
        rule.activityRule.scenario.recreate()
        rule.waitUntil(20000) { rule.onAllNodesWithText("Your first visit").fetchSemanticsNodes().isNotEmpty() }
        nav("Directory");rule.onNodeWithText("119 places").assertExists()
    }
}
