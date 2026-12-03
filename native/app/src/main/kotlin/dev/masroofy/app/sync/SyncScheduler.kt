package dev.masroofy.app.sync

import android.content.Context
import androidx.work.*
import dev.masroofy.app.MasroofyApp
import java.util.concurrent.TimeUnit

/** جدولة المزامنة التلقائية: دورية كل 15 دقيقة (أقل حد في Android) + فورية بعد كل تعديل (بتتجمّع في تأخير ثواني) + عند فتح التطبيق/وصول تغيير من السحابة. */
object SyncScheduler {
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensurePeriodic(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("masroofy-sync-periodic", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(net).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    }

    /** مزامنة بعد ثواني. التكرار بيستبدل اللي قبله (debounce). مش بتعمل حاجة لو الحساب مش مربوط. */
    fun kick(ctx: Context, delaySeconds: Long = 3) {
        val app = ctx.applicationContext as? MasroofyApp ?: return
        if (!app.isLinked || !app.reg.syncEnabled) return
        WorkManager.getInstance(ctx).enqueueUniqueWork("masroofy-sync-now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    }

    fun cancel(ctx: Context) { WorkManager.getInstance(ctx).cancelUniqueWork("masroofy-sync-periodic"); WorkManager.getInstance(ctx).cancelUniqueWork("masroofy-sync-now") }
}
