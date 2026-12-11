package edu.rit.campus.app
import androidx.test.platform.app.InstrumentationRegistry
import edu.rit.campus.app.data.AdminAccess
import org.junit.Test
import org.junit.Assume.assumeTrue
/** Explicit operator provisioning; no submission credential is stored in source. */
class SubmissionSetupTest {
 @Test fun configureLocalPin() {
  val args=InstrumentationRegistry.getArguments()
  assumeTrue(args.getString("configureSubmission")=="true")
  val pin=requireNotNull(args.getString("submissionPin"))
  require(pin.matches(Regex("[0-9]{5,12}")))
  val context=InstrumentationRegistry.getInstrumentation().targetContext
  context.getSharedPreferences("campus-admin",0).edit().clear().commit()
  val admin=AdminAccess(context)
  admin.setInitialPin(pin)
  check(admin.unlock(pin))
 }
}
