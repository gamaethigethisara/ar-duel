package com.thisara.arduel
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.ActivityTestRule
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @Suppress("DEPRECATION") private val activity = ActivityTestRule(MainActivity::class.java, false, true)
    @get:Rule val chain: RuleChain = RuleChain.outerRule(GrantPermissionRule.grant("android.permission.CAMERA")).around(activity)
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val dev = UiDevice.getInstance(ins)
    private fun shot(n: String) { dev.takeScreenshot(File(ins.targetContext.getExternalFilesDir(null), "$n.png")) }
    private fun tap(s: String) { val o = dev.wait(Until.findObject(By.text(s)), 15000); assertNotNull("button $s", o); o.click() }

    /** The real detector must find the person, near and small, and put the crosshair on them. */
    @Test fun seesPeople() {
        for (n in listOf("person_near", "person_far")) {
            val bmp = ins.context.assets.open("$n.jpg").use { BitmapFactory.decodeStream(it) }
            val t = Tracker {}; var b: Body? = null; val s = SystemClock.elapsedRealtime(); var i = 0
            while (b == null && i++ < 12) b = t.look(bmp, 0, 0)
            Log.i("ARDUEL", "$n tries=$i ms=${SystemClock.elapsedRealtime() - s} head=${b?.headX},${b?.headY} torso=${b?.torso} head zone=${b?.zoneAt(b.headX, b.headY)} centre=${b?.zoneAt()}")
            assertNotNull(n, b); assertEquals(Zone.HEAD, b!!.zoneAt(b.headX, b.headY)); assertTrue(kotlin.math.abs(b.headX) < .12f)
            assertNull(b.zoneAt(.8f, 0f)); t.close()
        }
    }

    @Test fun practice() {
        dev.wait(Until.findObject(By.text("Practice alone")), 20000); SystemClock.sleep(1500); shot("1_home")
        tap("Practice alone"); SystemClock.sleep(1500); shot("2_countdown"); SystemClock.sleep(4500); shot("3_ready")
        val w = dev.displayWidth; val h = dev.displayHeight
        dev.swipe(w * 9 / 10, h * 8 / 10, w * 9 / 10, h * 8 / 10, 2); shot("4_fire")
        dev.swipe(w * 9 / 10, h * 8 / 10, w * 9 / 10, h * 8 / 10, 2)
        ins.runOnMainSync { val f = MainActivity::class.java.getDeclaredField("match"); f.isAccessible = true; (f.get(activity.activity) as Match).reload() }
        SystemClock.sleep(500); shot("5_reload"); dev.pressBack(); assertNotNull(dev.wait(Until.findObject(By.text("Create game")), 8000))
    }

    /** The test plays the second phone over a real socket. */
    @Test fun duelOverNetwork() {
        tap("Create game"); SystemClock.sleep(1200); shot("6_host")
        val inbox = LinkedBlockingQueue<String>()
        val foe = Link(dial(InetAddress.getByName("127.0.0.1"), listOf(Route.Default)), "Kasun", { inbox.add("ready") }, { inbox.add(it) }, { inbox.add("lost") })
        foe.open(); assertEquals("ready", inbox.poll(10, TimeUnit.SECONDS)); SystemClock.sleep(6000)
        foe.send("HIT B"); assertEquals("HP 75", inbox.poll(5, TimeUnit.SECONDS)); foe.send("HP 50")
        ins.runOnMainSync {
            fun get(n: String) = MainActivity::class.java.getDeclaredField(n).run { isAccessible = true; get(activity.activity) }
            val v = get("view") as GameView; v.body = stand(SystemClock.elapsedRealtime() + 2500)
        }
        SystemClock.sleep(400); shot("7_hurt")
        foe.send("HIT H"); assertEquals("HP 25", inbox.poll(5, TimeUnit.SECONDS)); foe.send("HIT H")
        assertEquals("HP 0", inbox.poll(5, TimeUnit.SECONDS)); assertEquals("DOWN 1", inbox.poll(5, TimeUnit.SECONDS)); SystemClock.sleep(900); shot("8_down")
        assertEquals("UP", inbox.poll(8, TimeUnit.SECONDS)); for (i in 1..5) foe.send("DOWN $i")
        assertNotNull(dev.wait(Until.findObject(By.text("You win")), 8000)); shot("9_win")
        foe.close(); assertNotNull(dev.wait(Until.findObject(By.textContains("Kasun left")), 8000))
        tap("Join game"); SystemClock.sleep(1500); shot("10_join")
    }

    private fun stand(at: Long): Body {
        val x = FloatArray(33); val y = FloatArray(33) { -.2f }
        x[7] = .02f; x[8] = -.02f; x[11] = .07f; x[12] = -.07f; x[23] = .05f; x[24] = -.05f
        for (i in 11..12) y[i] = -.13f; for (i in 23..24) y[i] = .07f
        return Body(x, y, FloatArray(33) { if (it < 13 || it in 23..24) .9f else 0f }, at, 16f / 9)
    }
}
