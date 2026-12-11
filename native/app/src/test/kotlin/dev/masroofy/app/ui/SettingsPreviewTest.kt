package dev.masroofy.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ApplicationProvider
import dev.masroofy.app.MasroofyApp
import dev.masroofy.core.Account
import dev.masroofy.core.AccountType
import dev.masroofy.core.Ledger
import dev.masroofy.core.Tx
import dev.masroofy.core.TxType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * بيرسم شاشة الإعدادات وشاشة الأدوات من نفس كود التطبيق (Robolectric على JVM، من غير محاكي)،
 * ويكتبهم PNG في build/ui-preview عشان CI ينشرهم مع كل بناء.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi", application = MasroofyApp::class)
class SettingsPreviewTest {

    private fun demoLedger(): Ledger {
        val accs = listOf(
            Account("a1", "المحفظة", AccountType.WALLET, 1250.0),
            Account("a2", "البنك الأهلي", AccountType.BANK, 8400.0),
            Account("a3", "كاش في البيت", AccountType.CASH, 380.0),
            Account("a4", "ذهب", AccountType.GOLD, 12.0, karat = 21)
        )
        val txs = listOf(
            Tx("t1", TxType.OUT, "2026-12-10T09:20", acc = "a1", amt = 45.0, cat = "مواصلات", note = "مشوار الشغل", egp = 45.0),
            Tx("t2", TxType.OUT, "2026-12-09T18:05", acc = "a2", amt = 320.0, cat = "أكل", note = "عشاء", egp = 320.0),
            Tx("t3", TxType.IN, "2026-12-01T10:00", acc = "a2", amt = 9000.0, cat = "راتب", egp = 9000.0)
        )
        return Ledger(accs, txs)
    }

    private fun shot(act: androidx.fragment.app.FragmentActivity, name: String, h: Int, content: @Composable () -> Unit) {
        val w = 1080
        lateinit var view: ComposeView
        act.runOnUiThread {
            view = ComposeView(act)
            view.setContent { MasroofyTheme { Surface(Modifier.fillMaxSize()) { content() } } }
            act.setContentView(view)
        }
        repeat(6) { ShadowLooper.idleMainLooper(); Thread.sleep(60) }
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        repeat(6) { ShadowLooper.idleMainLooper(); Thread.sleep(60) }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        act.runOnUiThread { view.draw(canvas) }
        ShadowLooper.idleMainLooper()
        val out = File("build/ui-preview/$name.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PREVIEW_OK " + out.absolutePath + " " + bmp.width + "x" + bmp.height)
        // نتأكد إن الصورة فيها محتوى فعلًا (مش فاضية)
        var nonEmpty = 0
        for (y in 0 until h step 20) for (x in 0 until w step 20) if (bmp.getPixel(x, y) != 0) nonEmpty++
        println("PREVIEW_PIXELS $name $nonEmpty")
        check(nonEmpty > 500) { "الصورة فاضية: $name" }
    }

    private fun envFor(act: androidx.fragment.app.FragmentActivity, app: MasroofyApp): Env =
        Env(act, app, app.openRepo(), demoLedger(), emptyList(), SnackbarHostState(),
            CoroutineScope(Dispatchers.Unconfined), emptyList(), emptyMap(), emptyMap(), 0)

    @Test fun settings() {
        val app = ApplicationProvider.getApplicationContext<MasroofyApp>()
        val act = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
        shot(act, "settings", 1400) { SettingsTab(envFor(act, app), {}, {}, {}, previewEmail = "mohamed.mansour@gmail.com") }
    }

    @Test fun settingsGroup() {
        val app = ApplicationProvider.getApplicationContext<MasroofyApp>()
        val act = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
        shot(act, "settings-group", 2400) { SettingsGroupScreen(envFor(act, app), {}, {}, {}, previewEmail = "mohamed.mansour@gmail.com") }
    }

    @Test fun settingsOpen() {
        val app = ApplicationProvider.getApplicationContext<MasroofyApp>()
        val act = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
        shot(act, "settings-open", 3200) { SettingsGroupScreen(envFor(act, app), {}, {}, {}, previewEmail = "mohamed.mansour@gmail.com", previewOpen = "sync") }
    }

    @Test fun tools() {
        val app = ApplicationProvider.getApplicationContext<MasroofyApp>()
        val act = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
        shot(act, "tools", 1050) { ToolsHubScreen(envFor(act, app), {}, {}) }
    }

    @Test fun ops() {
        val app = ApplicationProvider.getApplicationContext<MasroofyApp>()
        val act = Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
        val l = Ledger(
            listOf(
                Account("a1", "المحفظة", AccountType.WALLET, 1250.0),
                Account("a2", "سيولة", AccountType.CASH, 300.0)
            ),
            listOf(
                dev.masroofy.core.Tx("t1", dev.masroofy.core.TxType.TRUST_IN, "2026-12-11T13:23", acc = "a1", amt = 35.0, ref = "tr1", egp = 35.0),
                dev.masroofy.core.Tx("t2", dev.masroofy.core.TxType.OUT, "2026-12-11T02:18", acc = "a1", amt = 10.0, cat = "صدقة", egp = 10.0),
                dev.masroofy.core.Tx("t3", dev.masroofy.core.TxType.MOVE, "2026-12-11T02:17", acc = "a2", to = "a1", amt = 300.0),
                dev.masroofy.core.Tx("t4", dev.masroofy.core.TxType.OUT, "2026-12-10T12:01", acc = "a1", amt = 10.0, egp = 10.0),
                dev.masroofy.core.Tx("t5", dev.masroofy.core.TxType.TRUST_OUT, "2026-12-10T22:31", acc = "a1", amt = 200.0, ref = "tr1", kind = "spend", egp = 200.0),
                dev.masroofy.core.Tx("t6", dev.masroofy.core.TxType.OUT, "2026-12-09T19:10", acc = "a1", amt = 75.0, cat = "أكل", note = "عشاء مع الشغل في مطعم جنب البيت", egp = 75.0),
                dev.masroofy.core.Tx("t7", dev.masroofy.core.TxType.UNKNOWN, "2026-12-09T08:00", acc = "a1", amt = 5.0, egp = 5.0)
            ),
            trusts = listOf(dev.masroofy.core.Trust("tr1", "أولاد"))
        )
        shot(act, "ops", 1700) { OpsTab(l, {}) }
    }
}
