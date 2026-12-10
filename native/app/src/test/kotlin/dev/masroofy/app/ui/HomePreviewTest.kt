package dev.masroofy.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import dev.masroofy.core.Account
import dev.masroofy.core.AccountType
import dev.masroofy.core.Ledger
import dev.masroofy.core.Tx
import dev.masroofy.core.TxType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * يرسم شاشة الرئيسية الحقيقية (نفس الكود اللي في التطبيق) على JVM من غير محاكي،
 * ويكتبها PNG في docs/ui/home.png عشان تبقى صورة نشوف بيها الشكل على أي جهاز.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class HomePreviewTest {

    @get:Rule
    val rule = createComposeRule()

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
            Tx("t3", TxType.IN, "2026-12-01T10:00", acc = "a2", amt = 9000.0, cat = "راتب", egp = 9000.0),
            Tx("t4", TxType.OUT, "2026-12-08T12:00", acc = "a1", amt = 60.0, cat = "مواصلات", egp = 60.0),
            Tx("t5", TxType.OUT, "2026-12-07T20:00", acc = "a3", amt = 150.0, cat = "أكل", egp = 150.0),
            Tx("t6", TxType.OUT, "2026-12-06T09:00", acc = "a1", amt = 35.0, cat = "مواصلات", egp = 35.0)
        )
        return Ledger(accs, txs)
    }

    private val budgets = mapOf("مواصلات" to 300.0, "أكل" to 2000.0)

    @Test
    fun home() {
        rule.setContent {
            MasroofyTheme {
                Surface(Modifier.fillMaxSize()) { HomeTab(demoLedger(), budgets) }
            }
        }
        rule.waitForIdle()
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val out = File("build/ui-preview/home.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PREVIEW_OK " + out.absolutePath + " " + bmp.width + "x" + bmp.height)
        check(bmp.width > 100 && bmp.height > 100) { "الصورة فاضية" }
    }
}
