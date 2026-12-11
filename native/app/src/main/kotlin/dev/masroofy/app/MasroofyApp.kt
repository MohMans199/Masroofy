package dev.masroofy.app

import android.app.Application
import android.content.Context
import dev.masroofy.app.data.MasroofyDb
import dev.masroofy.app.data.Repository
import dev.masroofy.app.data.RoomLocal
import dev.masroofy.app.security.PinStore
import dev.masroofy.app.sync.SyncScheduler
import java.io.File

class MasroofyApp : Application() {
    /** بيتفتح أول ما يحتاجه حد: لو الـKeystore على الجهاز باظ، التطبيق يفتح برضه بدل ما يقع في الأولى. */
    val pins: PinStore by lazy { PinStore(this) }
    lateinit var reg: Registry; private set
    private val dbs = HashMap<String, MasroofyDb>()
    private var repoCache: Pair<String, Repository>? = null

    override fun onCreate() {
        super.onCreate(); reg = Registry(this)
        if (isLinked) SyncScheduler.ensurePeriodic(this)
        // لو WorkManager لسه ما اتهيّأش لأي سبب، التطبيق يفتح عادي بدل ما يقع في الأولى
        runCatching { dev.masroofy.app.notify.Reminders.schedule(this) }
    }

    private val boot get() = getSharedPreferences("masroofy_boot", Context.MODE_PRIVATE)
    /** هل في إعداد أولي (رقم سري + ملف محلي)؟ لو أيوه التطبيق بيفتح مباشرة من Room بدون أي اتصال. */
    val profileId: String? get() = boot.getString("profile", null)
    val deviceId: String get() = reg.deviceId
    val owner: String get() = reg.owner
    val isLinked: Boolean get() = owner != "local"

    fun createProfile(id: String = "local-" + java.util.UUID.randomUUID().toString().take(8)) { boot.edit().putString("profile", id).apply() }

    /** اسم ملف القاعدة. قاعدة alpha القديمة (masroofy-<profileId>.db) بتفضل هي "الرئيسي" للمالك المحلي. */
    fun dbFile(owner: String, pid: String): String =
        if (owner == "local" && pid == "main") "masroofy-${profileId ?: "local"}.db" else "masroofy-$owner-$pid.db"

    @Synchronized fun dbFor(pid: String, owner: String = this.owner): MasroofyDb = dbs.getOrPut(dbFile(owner, pid)) { MasroofyDb.open(this, dbFile(owner, pid)) }

    @Synchronized fun openRepo(pid: String = reg.activePid): Repository {
        val key = "$owner/$pid"
        repoCache?.let { if (it.first == key) return it.second }
        return Repository(dbFor(pid), deviceId) { SyncScheduler.kick(this) }.also { repoCache = key to it }
    }

    /** مخزن المزامنة للمالك الحالي (كل الملفات الشخصية). */
    fun local(): RoomLocal { val o = owner
        return RoomLocal({ pid -> dbFor(pid, o) }, deviceId, { reg.profiles(o) }, { l, g -> reg.setProfiles(o, l, g) }, { reg.lastPull(o) }, { reg.setLastPull(o, it) }) }

    /**
     * ربط حساب جوجل/بريد: لو الجهاز لسه "محلي" والحساب ده ملوش قاعدة على الجهاز، بنتبنّى بيانات الجهاز (نقل ملفات القاعدة) عشان ما يحصلش فقد،
     * وبتتدمج مع السحابة بالمزامنة (مش بتستبدلها). لو الحساب ليه بيانات على الجهاز، بنفتحها كما هي. بيانات أي مالك تاني بتفضل محفوظة ومفصولة.
     * بيرجّع نص بيوصف اللي حصل.
     */
    @Synchronized fun linkOwner(uid: String): String {
        val old = owner; if (old == uid) return "الحساب مربوط بالفعل."
        repoCache = null
        if (old == "local" && !getDatabasePath(dbFile(uid, "main")).exists()) {
            val (list, _) = reg.profiles("local")
            for (pid in list.map { it["id"].toString() }.ifEmpty { listOf("main") }) {
                val src = dbFile("local", pid); val dst = dbFile(uid, pid)
                dbs.remove(src)?.close()
                if (getDatabasePath(src).exists()) listOf("", "-wal", "-shm", "-journal").forEach { sfx -> val f = File(getDatabasePath(src).path + sfx); if (f.exists()) f.renameTo(File(getDatabasePath(dst).path + sfx)) }
            }
            reg.copyProfiles("local", uid); reg.owner = uid
            SyncScheduler.ensurePeriodic(this); markAllDirty()
            return "اتربط الحساب وبيانات الجهاز اتنقلت له. هتتدمج مع بيانات السحابة بالمزامنة."
        }
        reg.owner = uid; SyncScheduler.ensurePeriodic(this)
        return if (old == "local") "اتربط الحساب. بيانات الجهاز المحلية فضلت محفوظة لوحدها." else "اتبدّل الحساب. بيانات الحساب السابق فضلت على الجهاز ومفصولة."
    }

    /** يعلّم كل المستندات (state + كل الشهور + قائمة الملفات) للرفع: بنستخدمها عند الربط الأول وبعد الاستيراد، والدمج بيمنع أي استبدال. */
    fun markAllDirty() { val l = local(); val (list, _) = l.profiles()
        l.enqueue("", "profiles")
        for (pid in list.map { it["id"].toString() }) { l.enqueue(pid, "state"); l.monthKeys(pid).forEach { l.enqueue(pid, it) } } }

    /** فصل الحساب: بنوقف المزامنة بس، وبيانات الجهاز تفضل ظاهرة ومحفوظة (مفيش حاجة بتتمسح). */
    fun unlink() { reg.syncEnabled = false; SyncScheduler.cancel(this) }
}
