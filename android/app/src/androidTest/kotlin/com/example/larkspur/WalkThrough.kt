package com.example.larkspur

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern
import org.junit.Test
import org.junit.runner.RunWith

/** Walks through the shop as a customer does, Signet's ID page in the browser included. Start the server with test keys first (see the README). */
@RunWith(AndroidJUnit4::class)
class WalkThrough {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val phone = UiDevice.getInstance(instrumentation)
    private val email = "ada-${System.currentTimeMillis()}@example.com"

    @Test
    fun aCustomerSignsUpOrdersShowsAnIdAndComesBack() {
        open()
        phone.wait(Until.findObject(By.text("Sign out")), 5_000)?.click()
        type("First name", "Ada")
        type("Last name", "Lovelace")
        type("Email", email)
        type("Password", "climbing-42")
        tap(By.text("Create account"))

        tap(By.desc("Add Trailhead 40L pack"))
        tap(By.text("Place order: $129"))
        see(By.text("Thank you, Ada"))
        tap(By.text("Back to the shop"))

        tap(By.desc("Add Folding camp knife"))
        tap(By.text("Place order: $38"))
        tap(By.text("Check my ID"))
        // Signet's page, in the browser. With test keys it offers the ways a check can end, instead of the camera.
        tap(By.text(Pattern.compile("Approved.*live selfie.*", Pattern.DOTALL)))
        tap(By.text("Skip to the result"))
        // The page goes back to the app by itself after a moment. Its link does the same.
        if (!phone.wait(Until.hasObject(By.text("Thank you, Ada")), 10_000)) tap(By.text("Return to Larkspur"))
        see(By.text("Thank you, Ada"))

        tap(By.text("Sign out"))
        tap(By.text("I have an account"))
        type("Email", email)
        type("Password", "climbing-42")
        tap(By.text("Sign in"))
        see(By.textStartsWith("Hello Ada"))
    }

    private fun open() {
        val context = instrumentation.targetContext
        context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun see(what: BySelector): UiObject2 {
        phone.wait(Until.findObject(what), 60_000)?.let { return it }
        // It may be further down the page.
        phone.findObject(By.scrollable(true))?.scrollUntil(Direction.DOWN, Until.findObject(what))?.let { return it }
        throw AssertionError("$what is not on the screen. There is:\n${ByteArrayOutputStream().also(phone::dumpWindowHierarchy)}")
    }

    private fun tap(what: BySelector) = see(what).click()

    private fun type(field: String, text: String) {
        val label = see(By.text(field))
        (generateSequence(label) { it.parent }.first { it.className == "android.widget.EditText" }).text = text
    }
}
