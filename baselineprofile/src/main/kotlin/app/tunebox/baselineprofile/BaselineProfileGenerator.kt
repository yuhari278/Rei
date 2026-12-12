package app.tunebox.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What people do first: open the app, play a song and open the player and its queue, scroll
 * Home (its grid, rows and lists), and visit the other tabs. The code these run is what the
 * profile has compiled ahead of time.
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
        // Home is loaded once its first shelf is there: Quick picks signed in, Song mixes not.
        device.wait(Until.hasObject(By.text(FIRST_SHELF).pkg(packageName)), HOME_TIMEOUT_MS)
        device.wait(Until.hasObject(By.scrollable(true).pkg(packageName)), HOME_TIMEOUT_MS)
        playerAndQueue()

        // Looked up afresh each time: Home's list is replaced as more of it loads.
        repeat(2) { fling(Direction.DOWN) }
        fling(Direction.UP)
        for (tab in listOf("Search", "Library", "Home")) {
            device.findObject(By.text(tab).pkg(packageName))?.click()
            device.waitForIdle()
        }
    }

    /**
     * Start the first song on Home, open the player, pause it (so the run stays quiet), pull
     * the queue up and put it away both ways, then close the player again.
     */
    private fun MacrobenchmarkScope.playerAndQueue() {
        val header = device.findObject(By.text(FIRST_SHELF).pkg(packageName)) ?: return
        val width = device.displayWidth
        val height = device.displayHeight
        // The first song sits just under the shelf's title: a tile, or a row in the list.
        val below = if (header.text == "Quick picks") width * 18 / 100 else width * 13 / 100
        device.click(header.visibleBounds.left + width * 15 / 100, header.visibleBounds.bottom + below)
        // The mini player's button says Pause once the song is playing.
        val miniPause = device.wait(Until.findObject(By.desc("Pause").pkg(packageName)), PLAYER_TIMEOUT_MS) ?: return
        device.click(width / 2, miniPause.visibleCenter.y)
        device.wait(Until.hasObject(By.desc("Queue").pkg(packageName)), PLAYER_TIMEOUT_MS)
        device.findObjects(By.desc("Pause").pkg(packageName)).maxByOrNull { it.visibleBounds.width() }?.click()
        // Past the player's opening, once the queue has been built out of sight.
        Thread.sleep(QUEUE_READY_MS)
        repeat(2) {
            device.swipe(width / 2, height * 78 / 100, width / 2, height * 45 / 100, SWIPE_STEPS)
            device.waitForIdle()
            device.swipe(width / 2, height * 12 / 100, width / 2, height * 70 / 100, SWIPE_STEPS)
            device.waitForIdle()
        }
        device.findObject(By.desc("Queue").pkg(packageName))?.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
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
        val FIRST_SHELF: Pattern = Pattern.compile("Quick picks|Song mixes")
        const val PLAYER_TIMEOUT_MS = 15_000L
        const val QUEUE_READY_MS = 1_500L
        const val SWIPE_STEPS = 12
        const val PROFILING_APP_ID = "app.tunebox.debug.profile"
    }
}
