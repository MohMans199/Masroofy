package dev.masroofy.app.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import com.google.firebase.firestore.FirebaseFirestoreException
import dev.masroofy.app.MasroofyApp
import dev.masroofy.app.cloud.Cloud
import dev.masroofy.core.SyncCycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * عامل المزامنة: سحب+دمج+رفع (SyncCycle). أخطاء الشبكة → retry بتأخير تصاعدي والعمليات بتفضل معلّقة (مفيش فقد). أي خطأ تاني بيتسجّل ويظهر للمستخدم.
 */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as MasroofyApp; val reg = app.reg
        if (!app.isLinked || !reg.syncEnabled) return@withContext Result.success()
        val user = Cloud.user(app)
        if (user == null) { reg.lastError = "سجّل الدخول من الحساب والمزامنة عشان تكمل المزامنة."; return@withContext Result.success() }
        if (user.uid != app.owner) { reg.lastError = "الحساب المسجّل دخوله مختلف عن حساب بيانات الجهاز."; return@withContext Result.success() }
        try {
            val rep = SyncCycle(app.local(), FirestoreRemote(user.uid), app.deviceId, "").run()
            reg.lastOk = System.currentTimeMillis(); reg.lastError = ""; reg.lastConflicts = rep.conflicts
            Cloud.touchDevice(app, user.uid, app.deviceId)   // best-effort: سجل الأجهزة المربوطة (يظهر في الموقع)
            Result.success()
        } catch (e: Exception) {
            val net = e is IOException || (e is FirebaseFirestoreException && e.code in listOf(FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED, FirebaseFirestoreException.Code.ABORTED)) ||
                (e.cause is IOException) || (e.cause as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.UNAVAILABLE
            if (net) { reg.lastError = "مفيش اتصال. العمليات محفوظة وهتتزامن أول ما النت يرجع."; Result.retry() }
            else { reg.lastError = friendly(e); Result.success() }
        }
    }

    /** رسالة عربية واضحة بدل نص الاستثناء الخام. */
    private fun friendly(e: Exception): String {
        val f = (e as? FirebaseFirestoreException) ?: (e.cause as? FirebaseFirestoreException)
        return when (f?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "السيرفر رفض الصلاحية. اتأكد إن قواعد Firestore منشورة وإنك داخل بنفس الحساب اللي ليه البيانات."
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> "الجلسة انتهت. سجّل دخول تاني من الحساب والمزامنة."
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "تجاوزت حد الاستخدام أو حجم المستند. جرّب بعد شوية."
            else -> (e.cause?.message ?: e.message ?: "خطأ في المزامنة").take(200)
        }
    }
}
