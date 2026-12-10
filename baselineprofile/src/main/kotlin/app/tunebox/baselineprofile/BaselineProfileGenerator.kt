package app.tunebox.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What people do first: open the app, scroll Home (its grid, rows and lists), and visit
 * the other tabs. The code these run is what the profile has compiled ahead of time.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(
        // The profiling builds' own ID (see app/build.gradle.kts), never your installed app's.
        packageName = InstrumentationRegistry.getArguments().getString("targetAppId") ?: PROFILING_APP_ID,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        // Home is loaded once its first shelf is there.
        device.wait(Until.hasObject(By.textContains("Quick picks").pkg(packageName)), HOME_TIMEOUT_MS)
        device.wait(Until.hasObject(By.scrollable(true).pkg(packageName)), HOME_TIMEOUT_MS)

        // Looked up afresh each time: Home's list is replaced as more of it loads.
        repeat(2) { fling(Direction.DOWN) }
        fling(Direction.UP)
        for (tab in listOf("Search", "Library", "Home")) {
            device.findObject(By.text(tab).pkg(packageName))?.click()
            device.waitForIdle()
        }
    }

    /** Fling Home's list: the tallest scrollable (the Quick picks pager scrolls too, sideways). */
    private fun MacrobenchmarkScope.fling(direction: Direction) {
        try {
            val list = device.findObjects(By.scrollable(true).pkg(packageName))
                .maxByOrNull { it.visibleBounds.height() } ?: return
            list.setGestureMargin(device.displayWidth / 5)
            list.fling(direction)
        } catch (e: StaleObjectException) {
            // Replaced mid-gesture; the next fling finds the new one.
        }
        device.waitForIdle()
    }

    private companion object {
        const val HOME_TIMEOUT_MS = 20_000L
        const val PROFILING_APP_ID = "app.tunebox.debug.profile"
    }
}
