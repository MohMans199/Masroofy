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

    private val ledgerBase: Flow<Ledger> = combine(db.accounts().observe(), db.txs().observe(), db.debts().observe(), db.trusts().observe(), db.rates().observe()) { a, t, d, tr, r ->
        val book = Rates.fromState(r.associate { it.key to it.value as Any? })
        Ledger(a.map { it.toCore() }, t.mapNotNull { it.toCore() }, d.map { it.toCore() }, tr.map { it.toCore() }, book)
    }
    /** صافي الثروة بيشمل الجمعيات والاستثمارات زي الموقع (Items.jamsNet / Items.invValue). */
    val ledger: Flow<Ledger> = combine(ledgerBase, db.jams().observe(), db.invs().observe(), db.txs().observe()) { l, jm, iv, tx ->
        val txj = tx.map { it.toJ() }
        Ledger(l.accounts, l.txs, l.debts, l.trusts, l.priceBook, Items.jamsNet(jm.map { it.toJ() }, txj), Items.invValue(iv.map { it.toJ() }))
    }
    /** الحركات الحية بصيغة الموقع (فيها idx/mk وأي حقول إضافية): بتتستخدم لحسابات الجمعيات والأقساط. */
    val txJs: Flow<List<J>> = db.txs().observe().map { l -> l.map { it.toJ() } }
    val trashed: Flow<List<J>> = db.txs().observeDeleted().map { l -> l.map { it.toJ() } }
    val audit = db.audit().recent(150)
    val budgets: Flow<Map<String, Double>> = db.budgets().observe().map { l -> l.associate { it.cat to it.amt } }
    val settings: Flow<Map<String, String>> = db.settings().observeAll().map { l -> l.associate { it.key to it.value } }
    val ratesInfo: Flow<Pair<Map<String, Double>, String>> = combine(db.rates().observe(), db.settings().observeAll()) { r, s -> r.associate { it.key to it.value } to (s.firstOrNull { it.key == "rates_src" }?.value ?: "") }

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

    /** تعديل حركة دخل/مصروف (المبلغ/البند/الملاحظة). التاريخ ثابت عشان الحركة ما تتنقلش بين مستندات الشهور في المزامنة. */
    suspend fun editTx(id: String, amt: Double, cat: String, note: String) {
        require(amt > 0) { "المبلغ لازم يكون أكبر من صفر" }
        db.withTransaction {
            val cur = db.txs().get(id) ?: error("الحركة مش موجودة"); require(!cur.deleted) { "الحركة محذوفة" }
            val prev = cur.toJ(); val oa = WebSync.num(prev["amt"])
            val j = Actions.editTx(prev, amt, cat, note, System.currentTimeMillis())
            db.txs().upsert(txFromJ(j, deviceId)); audit("update", "tx", id, "$oa -> $amt"); dirty(WebSync.monthKey(cur.ts))
        }; onChanged()
    }

    /** حذف مع أثر (tombstone) عشان ما تترجعش من جهاز قديم، ويتزامن مع الموقع. */
    suspend fun deleteTx(id: String) { db.withTransaction { removeTxInner(id) }; onChanged() }
    private suspend fun removeTxInner(id: String) {
        val cur = db.txs().get(id) ?: return; if (cur.deleted) return
        val now = System.currentTimeMillis()
        db.txs().upsert(cur.copy(deleted = true, updatedAt = now, version = cur.version + 1))
        db.tombs().add(TombEntity(id, now)); audit("delete", "tx", id, "${cur.type} ${cur.amt}"); dirty(WebSync.monthKey(cur.ts), "state")
    }

    // ===================== الديون / الأمانات / الجمعيات / الأقساط / الأهداف / الاستثمارات =====================
    private fun prefix(kind: String) = mapOf("debts" to "d", "trusts" to "t", "jams" to "j", "bills" to "b", "goals" to "g", "invs" to "i")[kind] ?: "x"
    private fun nowTs() = java.time.LocalDateTime.now().withSecond(0).withNano(0).toString()
    fun newItemId(kind: String) = newId(prefix(kind))

    private suspend fun putItem(kind: String, j: J, now: Long) {
        when (kind) { "debts" -> db.debts().upsert(debtFromJ(j, now)); "trusts" -> db.trusts().upsert(trustFromJ(j, now)); "jams" -> db.jams().upsert(jamFromJ(j, now))
            "goals" -> db.goals().upsert(goalFromJ(j, now)); "bills" -> db.bills().upsert(billFromJ(j, now)); "invs" -> db.invs().upsert(invFromJ(j, now)); else -> error("نوع غير معروف: $kind") }
    }
    private suspend fun addRawInner(j: MutableMap<String, Any?>) {
        if (j["id"] == null) j["id"] = newId("t"); if (j["ts"] == null) j["ts"] = nowTs()
        require(WebSync.num(j["amt"]) > 0) { "المبلغ لازم يكون أكبر من صفر" }
        TxJson.touch(j, null, System.currentTimeMillis())
        val e = txFromJ(j, deviceId); db.txs().upsert(e); audit("create", "tx", e.id, "${e.type} ${e.amt}"); dirty(WebSync.monthKey(e.ts))
    }

    /** حفظ عنصر (جديد أو معدّل) + حركته المرتبطة (لو في) في معاملة واحدة. العنصر بيترفع مع مستند state والحركة مع شهرها. */
    suspend fun saveItem(kind: String, item: MutableMap<String, Any?>?, tx: MutableMap<String, Any?>? = null) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            if (item != null) { if (item["id"] == null) item["id"] = newItemId(kind); putItem(kind, item, now); audit("save", kind, item["id"].toString(), (item["name"] ?: item["who"] ?: "").toString()); dirty("state") }
            if (tx != null) addRawInner(tx)
        }; onChanged()
    }
    suspend fun addRawTx(tx: MutableMap<String, Any?>) = saveItem("debts", null, tx)

    /** حذف عنصر. الديون والاستثمارات بتمسح حركاتها معاها (زي الموقع)؛ باقي الأنواع الواجهة هي اللي بتمنع الحذف لو عليها حركات. */
    suspend fun deleteItem(kind: String, id: String) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            if (kind == "debts" || kind == "invs") db.txs().byRef(id).forEach { removeTxInner(it.id) }
            when (kind) {
                "debts" -> db.debts().all().firstOrNull { it.id == id }?.let { db.debts().upsert(it.copy(deleted = true, updatedAt = now)) }
                "trusts" -> db.trusts().all().firstOrNull { it.id == id }?.let { db.trusts().upsert(it.copy(deleted = true, updatedAt = now)) }
                "jams" -> db.jams().all().firstOrNull { it.id == id }?.let { db.jams().upsert(it.copy(deleted = true, updatedAt = now)) }
                "goals" -> db.goals().all().firstOrNull { it.id == id }?.let { db.goals().upsert(it.copy(deleted = true, updatedAt = now)) }
                "bills" -> db.bills().all().firstOrNull { it.id == id }?.let { db.bills().upsert(it.copy(deleted = true, updatedAt = now)) }
                "invs" -> db.invs().all().firstOrNull { it.id == id }?.let { db.invs().upsert(it.copy(deleted = true, updatedAt = now)) }
            }
            audit("delete", kind, id, ""); dirty("state")
        }; onChanged()
    }

    /** إلغاء تسجيل قسط جمعية (الموقع: jamUnpay). */
    suspend fun jamUnpay(jamId: String, idx: Int) {
        db.withTransaction { db.txs().byRef(jamId).firstOrNull { it.type == "jpay" && (it.toJ()["idx"] as? Number)?.toInt() == idx }?.let { removeTxInner(it.id) } }; onChanged()
    }

    /** استرجاع حركة محذوفة كنسخة جديدة (id جديد لأن القديم متسجل في المحذوفات)، زي trashRestore في الموقع. */
    suspend fun restoreCopy(j: J) {
        val m = LinkedHashMap(j); m["id"] = newId("t"); m["restoredFrom"] = j["id"]; m.remove("u"); m.remove("h")
        db.withTransaction { addRawInner(m); audit("restore", "tx", j["id"].toString(), "") }; onChanged()
    }

    // ===================== الحسابات =====================
    suspend fun updateAccount(id: String, name: String, archived: Boolean, pinned: Boolean) {
        db.withTransaction {
            val cur = db.accounts().get(id) ?: return@withTransaction
            val j = LinkedHashMap(cur.toJ()); j["name"] = name.trim(); if (archived) j["arch"] = true else j.remove("arch"); if (pinned) j["pin"] = true else j.remove("pin")
            db.accounts().upsert(accountFromJ(j, cur.ord, System.currentTimeMillis())); audit("update", "account", id, name); dirty("state")
        }; onChanged()
    }

    // ===================== التصنيفات والميزانيات والأسعار والإعدادات =====================
    suspend fun addCategory(kind: String, name: String) { require(name.isNotBlank()) { "اكتب اسم البند" }
        db.withTransaction { if (name.trim() !in db.categories().names(kind)) { db.categories().upsert(CategoryEntity(kind, name.trim(), db.categories().names(kind).size)); audit("create", "category", name, kind); dirty("state") } }; onChanged() }
    suspend fun removeCategory(kind: String, name: String) { db.withTransaction { db.categories().delete(kind, name); audit("delete", "category", name, kind); dirty("state") }; onChanged() }
    suspend fun setBudget(cat: String, amt: Double) { db.withTransaction { if (amt > 0) db.budgets().upsert(BudgetEntity(cat, amt)) else db.budgets().delete(cat); audit("update", "budget", cat, amt.toString()); dirty("state") }; onChanged() }

    /** تحديث الأسعار يدويًا (مفيش مصدر أونلاين في الإصدار ده). زي الموقع: الحركات القديمة بتحتفظ بسعرها، وبس الحركات اللي من غير egp بتتحسب. */
    suspend fun setRates(values: Map<String, Double>, src: String = "يدوي") {
        db.withTransaction {
            val now = System.currentTimeMillis(); val cur = db.rates().all().filter { it.key != "ts" }.associate { it.key to it.value }
            val next = LinkedHashMap(cur); values.forEach { (k, v) -> if (v > 0) next[k] = v }
            db.rates().clear(); next.forEach { (k, v) -> db.rates().upsert(RateEntity(k, v)) }; db.rates().upsert(RateEntity("ts", now.toDouble())); db.settings().put(SettingEntity("rates_src", src))
            val book = Rates.fromState(next.mapValues { it.value as Any? } + mapOf("ts" to now)); val accs = db.accounts().all().associateBy { it.id }
            val months = HashSet<String>()
            for (m in db.txs().monthKeys()) for (t in db.txs().month(m)) { if (t.deleted || (t.type != "in" && t.type != "out") || t.egp != 0.0) continue
                val a = accs[t.acc] ?: continue; val r = book.unitRate(a.unit, a.karat); if (r <= 0) continue
                val j = LinkedHashMap(t.toJ()); j["egp"] = t.amt * r; TxJson.touch(j, t.toJ(), now); db.txs().upsert(txFromJ(j, deviceId)); months += WebSync.monthKey(t.ts) }
            audit("update", "rates", "", values.toString()); dirty("state", *months.toTypedArray())
        }; onChanged()
    }
    suspend fun putSetting(k: String, v: String) { db.settings().put(SettingEntity(k, v)) }
    suspend fun getSetting(k: String): String? = db.settings().get(k)

    private suspend fun audit(action: String, entity: String, id: String, detail: String) =
        db.audit().insert(AuditEntity(newId("l"), System.currentTimeMillis(), action, entity, id, detail))

    private fun newId(p: String) = p + UUID.randomUUID().toString().replace("-", "").take(12)
}
