package dev.masroofy.app.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import dev.masroofy.app.MainActivity
import dev.masroofy.app.MasroofyApp
import dev.masroofy.app.data.toJ
import dev.masroofy.core.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * تذكيرات محلية (من غير إنترنت): أقساط الجمعيات، الأقساط والفواتير، مواعيد الديون، تأكيد الراتب، وأهداف الادخار.
 * WorkManager بيشغّل فحص يومي الساعة 9 صباحًا تقريبًا ويفضل شغال بعد إغلاق التطبيق وإعادة تشغيل الهاتف. (الاختبار على الجهاز لسه ما اتعملش.)
 * الراتب: التذكير بس بيطلب "تأكيد الاستلام"، ومفيش دخل بيتسجل قبل ما تأكد من جوه التطبيق.
 */
object Reminders {
    private const val CH = "masroofy_reminders"
    fun schedule(ctx: Context) {
        val now = LocalDateTime.now(); var first = now.toLocalDate().atTime(9, 0); if (!first.isAfter(now)) first = first.plusDays(1)
        val delay = java.time.Duration.between(now, first).toMillis()
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS).setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("masroofy-reminders", ExistingPeriodicWorkPolicy.UPDATE, req)
    }
    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun post(ctx: Context, id: Int, title: String, text: String) {
        if (!canNotify(ctx)) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH, "تذكيرات مصروفي", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, CH).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }
}

class ReminderWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): ListenableWorker.Result {
        val app = applicationContext as MasroofyApp
        runCatching {
            val db = app.dbFor(app.reg.activePid); val today = LocalDate.now()
            val txs = db.txs().live().map { it.toJ() }
            val jams = db.jams().all().filter { !it.deleted }.map { it.toJ() }; val bills = db.bills().all().filter { !it.deleted }.map { it.toJ() }; val debts = db.debts().all().filter { !it.deleted }.map { it.toJ() }
            val left = { x: J -> maxOf(0.0, WebSync.num(x["principal"]) - txs.filter { it["ref"] == x["id"] && it["t"] == "dpay" }.sumOf { WebSync.num(it["amt"]) }) }
            val prefs = applicationContext.getSharedPreferences("masroofy_reminders", Context.MODE_PRIVATE)
            if (prefs.getString("day", "") != today.toString()) {   // مرة واحدة في اليوم
                prefs.edit().putString("day", today.toString()).apply()
                Items.upcoming(1, jams, debts, bills, txs, today, left).forEachIndexed { i, e ->
                    Reminders.post(applicationContext, 100 + i, "${e.title}: ${e.sub}", "${String.format(java.util.Locale.US, "%,.0f", e.amt)} جنيه · " + (if (e.late) "متأخر" else if (e.date == today) "النهارده" else "بكرة")) }
                // الراتب: إعدادات محلية بس
                val st = db.settings(); val on = st.get("sal_on") == "1"; val day = st.get("sal_day")?.toIntOrNull() ?: 0
                if (on && day in 1..31 && today.dayOfMonth >= day && st.get("sal_last") != today.toString().take(7))
                    Reminders.post(applicationContext, 90, "هل استلمت الراتب؟", "افتح التطبيق وأكّد الاستلام عشان يتسجل الدخل. مش هيتسجل قبل ما تأكد.")
            }
        }
        return ListenableWorker.Result.success()
    }
}
