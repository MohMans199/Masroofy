package dev.masroofy.app.data

import androidx.room.withTransaction
import dev.masroofy.core.*
import kotlinx.coroutines.flow.*
import java.util.UUID

/**
 * الواجهة الوحيدة للبيانات. كل عملية مالية = معاملة Room واحدة: الحركة/العنصر + سجل تدقيق + عملية مزامنة. لا شيء يعتمد على الإنترنت.
 * بعد كل تعديل بننادي onChanged() (بتجدول مزامنة تلقائية لو الحساب مربوط، ومفيش أي تأثير لو مش مربوط).
 */
class Repository(private val db: MasroofyDb, private val deviceId: String, private val onChanged: () -> Unit = {}) {
    val accounts = db.accounts().observe()
    val txs = db.txs().observe()
    val pendingSync = db.sync().pendingCount()
    val conflicts = db.conflicts().open()
    /** عرض القوائم كـJSON بصيغة الموقع (للقراءة في الواجهة؛ الحقول الإضافية محفوظة). */
    val debtItems: Flow<List<J>> = db.debts().observe().map { l -> l.map { it.toJ() } }
    val trustItems: Flow<List<J>> = db.trusts().observe().map { l -> l.map { it.toJ() } }
    val jamItems: Flow<List<J>> = db.jams().observe().map { l -> l.map { it.toJ() } }
    val goalItems: Flow<List<J>> = db.goals().observe().map { l -> l.map { it.toJ() } }
    val billItems: Flow<List<J>> = db.bills().observe().map { l -> l.map { it.toJ() } }
    val invItems: Flow<List<J>> = db.invs().observe().map { l -> l.map { it.toJ() } }
    val categories = db.categories().observe()

    val ledger: Flow<Ledger> = combine(db.accounts().observe(), db.txs().observe(), db.debts().observe(), db.trusts().observe(), db.rates().observe()) { a, t, d, tr, r ->
        val book = Rates.fromState(r.associate { it.key to it.value as Any? })
        Ledger(a.map { it.toCore() }, t.mapNotNull { it.toCore() }, d.map { it.toCore() }, tr.map { it.toCore() }, book)
    }

    suspend fun seedIfEmpty() = db.withTransaction {
        if (db.categories().count() == 0) {   // نفس تصنيفات الموقع الافتراضية عشان ما تتكررش بعد الربط
            WebSync.DEF_OUT.forEachIndexed { i, n -> db.categories().upsert(CategoryEntity("out", n, i)) }
            WebSync.DEF_IN.forEachIndexed { i, n -> db.categories().upsert(CategoryEntity("in", n, i)) }
        }
    }

    /** يقول للمزامنة: المستند ده اتغيّر. */
    private suspend fun dirty(vararg docs: String) { docs.distinct().forEach { db.sync().enqueue(SyncOpEntity(docKey = it, op = "sync", payload = "", createdAt = System.currentTimeMillis())) } }

    data class ImportReport(val profile: String, val accounts: Int, val txs: Int, val skippedExisting: Int, val tombstones: Int, val jams: Int, val goals: Int, val bills: Int, val invs: Int, val debts: Int, val trusts: Int)

    /**
     * استيراد لقطة ملف شخصي (من Firestore/نسخة مشفرة/ملف JSON) داخل القاعدة دي. قراءة فقط من المصدر، ومش بيكتب في السحابة.
     * بيحافظ على المعرفات والتواريخ والحقول الإضافية. idempotent: اللي موجود بنفس الـid وأحدث (u) مش بيتبدّل، فالإعادة ما بتكرّرش حاجة.
     * بيعمل نسخة أمان قبل أي تعديل (المنادي مسؤول عن backup ملف القاعدة) ويسجل في سجل التدقيق.
     */
    suspend fun importSnapshot(s: ProfileSnapshot): ImportReport = db.withTransaction {
        val now = System.currentTimeMillis(); var skipped = 0; var nTx = 0
        val ex = db.txs().ids().toSet()
        s.txs.forEach { j ->
            val id = j["id"].toString(); val cur = if (id in ex) db.txs().get(id) else null
            if (cur != null && (cur.updatedAt >= WebSync.num(j["u"]).toLong())) { skipped++; return@forEach }
            db.txs().upsert(txFromJ(j, "import")); nTx++
        }
        s.tomb.forEach { id -> db.tombs().add(TombEntity(id, now)); db.txs().get(id)?.let { if (!it.deleted) db.txs().upsert(it.copy(deleted = true, updatedAt = now)) } }
        fun items(k: String) = (s.state[k] as? List<*>)?.mapNotNull { @Suppress("UNCHECKED_CAST") (it as? Map<String, Any?>) } ?: emptyList()
        val haveA = db.accounts().ids().toSet(); val haveD = db.debts().ids().toSet(); val haveT = db.trusts().ids().toSet()
        val jIds = db.jams().all().map { it.id }.toSet(); val gIds = db.goals().all().map { it.id }.toSet(); val bIds = db.bills().all().map { it.id }.toSet(); val iIds = db.invs().all().map { it.id }.toSet()
        var na = 0; var nd = 0; var nr = 0; var nj = 0; var ng = 0; var nb = 0; var ni = 0
        items("accounts").forEachIndexed { i, j -> if (j["id"].toString() !in haveA) { db.accounts().upsert(accountFromJ(j, i, now)); na++ } }
        items("debts").forEach { j -> if (j["id"].toString() !in haveD) { db.debts().upsert(debtFromJ(j, now)); nd++ } }
        items("trusts").forEach { j -> if (j["id"].toString() !in haveT) { db.trusts().upsert(trustFromJ(j, now)); nr++ } }
        items("jams").forEach { j -> if (j["id"].toString() !in jIds) { db.jams().upsert(jamFromJ(j, now)); nj++ } }
        items("goals").forEach { j -> if (j["id"].toString() !in gIds) { db.goals().upsert(goalFromJ(j, now)); ng++ } }
        items("bills").forEach { j -> if (j["id"].toString() !in bIds) { db.bills().upsert(billFromJ(j, now)); nb++ } }
        items("invs").forEach { j -> if (j["id"].toString() !in iIds) { db.invs().upsert(invFromJ(j, now)); ni++ } }
        val haveO = db.categories().names("out").toSet(); val haveI = db.categories().names("in").toSet()
        ((s.state["cats"] as? Map<*, *>)?.get("out") as? List<*>)?.map { it.toString() }?.filter { it !in haveO }?.forEachIndexed { i, n -> db.categories().upsert(CategoryEntity("out", n, haveO.size + i)) }
        ((s.state["cats"] as? Map<*, *>)?.get("in") as? List<*>)?.map { it.toString() }?.filter { it !in haveI }?.forEachIndexed { i, n -> db.categories().upsert(CategoryEntity("in", n, haveI.size + i)) }
        if (db.budgets().all().isEmpty()) (s.state["budgets"] as? Map<*, *>)?.forEach { (k, v) -> if (v is Number) db.budgets().upsert(BudgetEntity(k.toString(), v.toDouble())) }
        val rIn = s.state["rates"] as? Map<*, *>
        if (rIn != null && WebSync.num(rIn["ts"]) > (db.rates().all().firstOrNull { it.key == "ts" }?.value ?: 0.0)) {   // السعر الأحدث بس
            db.rates().clear(); rIn.forEach { (k, v) -> if (k == "src") db.settings().put(SettingEntity("rates_src", v.toString())) else if (v is Number) db.rates().upsert(RateEntity(k.toString(), v.toDouble())) }
        }
        audit("import", "snapshot", s.id, "accounts=$na txs=$nTx skipped=$skipped")
        dirty("state", *s.txs.map { WebSync.monthKey(it["ts"]?.toString() ?: "") }.filter { it.length > 2 }.toTypedArray())   // يترفع للسحابة عبر المزامنة (merge) لو الحساب مربوط
        ImportReport(s.name, na, nTx, skipped, s.tomb.size, nj, ng, nb, ni, nd, nr)
    }.also { onChanged() }

    suspend fun addAccount(name: String, type: AccountType, open: Double, unit: String = type.unit, karat: Int = 21) = db.withTransaction {
        require(name.isNotBlank()) { "اسم الحساب مطلوب" }
        val j = LinkedHashMap<String, Any?>().also { it["id"] = newId("a"); it["name"] = name.trim(); it["type"] = type.key; it["unit"] = unit; it["open"] = open; if (type == AccountType.GOLD) it["karat"] = karat }
        val e = accountFromJ(j, db.accounts().count(), System.currentTimeMillis())
        db.accounts().upsert(e); audit("create", "account", e.id, name); dirty("state")
    }.also { onChanged() }

    /** يحفظ حركة. يتحقق قبل الكتابة، والرصيد مش مخزّن (بيتحسب)، و u/h بنفس طريقة الموقع. */
    suspend fun addTxs(list: List<Tx>) { db.withTransaction { list.forEach { addTxInner(it) } }; onChanged() }
    suspend fun addTx(t: Tx) { db.withTransaction { addTxInner(t) }; onChanged() }

    private suspend fun addTxInner(t: Tx) {
        require(t.amt > 0) { "المبلغ لازم يكون أكبر من صفر" }
        if (t.type == TxType.MOVE) require(t.acc.isNotEmpty() && t.to.isNotEmpty() && t.acc != t.to) { "اختار حسابين مختلفين" }
        val j = TxJson.touch(TxJson.toJ(t), null, System.currentTimeMillis())
        val e = txFromJ(j, deviceId)
        db.txs().upsert(e); audit("create", "tx", e.id, "${e.type} ${e.amt}"); dirty(WebSync.monthKey(e.ts))
    }

    /** حذف مع أثر (tombstone) عشان ما تترجعش من جهاز قديم، ويتزامن مع الموقع. */
    suspend fun deleteTx(id: String) {
        db.withTransaction {
            val cur = db.txs().get(id) ?: return@withTransaction
            val now = System.currentTimeMillis()
            db.txs().upsert(cur.copy(deleted = true, updatedAt = now, version = cur.version + 1))
            db.tombs().add(TombEntity(id, now)); audit("delete", "tx", id, "${cur.type} ${cur.amt}"); dirty(WebSync.monthKey(cur.ts), "state")
        }
        onChanged()
    }

    private suspend fun audit(action: String, entity: String, id: String, detail: String) =
        db.audit().insert(AuditEntity(newId("l"), System.currentTimeMillis(), action, entity, id, detail))

    private fun newId(p: String) = p + UUID.randomUUID().toString().replace("-", "").take(12)
}
