package dev.masroofy.app.data

import dev.masroofy.core.*

/** تحويل بين كيانات Room وصيغة الموقع (J). raw هو المصدر لما يكون موجود؛ لو فاضي (بيانات alpha القديمة) بنبنيه من الأعمدة. */
@Suppress("UNCHECKED_CAST") private fun parseRaw(raw: String): J? = if (raw.isBlank()) null else runCatching { MiniJson.parse(raw) as? Map<String, Any?> }.getOrNull()
private fun str(x: Any?) = x?.toString() ?: ""
private fun dbl(x: Any?) = (x as? Number)?.toDouble() ?: (x as? String)?.toDoubleOrNull() ?: 0.0
fun J.json(): String = WebSync.stringify(this)

// ---- لـLedger / الواجهة ----
fun AccountEntity.toCore() = Account(id, name, AccountType.of(type), open, unit, karat, archived, pinned, ord)
fun TxEntity.toCore(): Tx? = TxType.of(type)?.let { Tx(id, it, ts, acc, toAcc, fromAcc, amt, amt2, sg, kind, ref, cat, note, reason, egp, deleted, updatedAt) }   // نوع مجهول: يتزامن لكن مش بيدخل الحسابات
fun Tx.toEntity(now: Long, device: String, raw: String = "") = TxEntity(id, type.key, ts, acc, to, from, amt, amt2, sg, kind, ref, cat, note, reason, egp, deleted, if (u > 0) u else now, 1, device, raw)
fun DebtEntity.toCore() = Debt(id, who, if (dir == "forMe") DebtDir.FOR_ME else DebtDir.ON_ME, principal, due)
fun TrustEntity.toCore() = Trust(id, name)

// ---- من الموقع (J) إلى كيان ----
fun accountFromJ(j: J, i: Int, now: Long, deleted: Boolean = false): AccountEntity {
    val t0 = str(j["type"]).ifEmpty { "other" }
    val type = AccountType.of(when (t0) { "usd" -> "fx"; "saving", "held", "owed" -> "other"; else -> t0 })
    val unit = str(j["unit"]).ifBlank { if (t0 == "usd") "USD" else type.unit }
    return AccountEntity(str(j["id"]), str(j["name"]), type.key, dbl(j["open"]), unit, (j["karat"] as? Number)?.toInt() ?: 21,
        j["arch"] == true, j["pin"] == true, (j["ord"] as? Number)?.toInt() ?: i, deleted, now, j.json())
}
fun txFromJ(j: J, device: String, deleted: Boolean = false): TxEntity {
    val u = WebSync.num(j["u"]).toLong()
    return TxEntity(str(j["id"]), str(j["t"]), str(j["ts"]), str(j["acc"]), str(j["to"]), str(j["from"]), dbl(j["amt"]), (j["amt2"] as? Number)?.toDouble(),
        (j["sg"] as? Number)?.toInt(), str(j["kind"]), str(j["ref"]), str(j["cat"]), str(j["note"]), str(j["reason"]), dbl(j["egp"]), deleted, u, 1, device, j.json())
}
fun debtFromJ(j: J, now: Long, deleted: Boolean = false) = DebtEntity(str(j["id"]), str(j["who"]), if (str(j["dir"]) == "forMe") "forMe" else "onMe", dbl(j["principal"]), str(j["due"]), str(j["note"]), deleted, now, j.json())
fun trustFromJ(j: J, now: Long, deleted: Boolean = false) = TrustEntity(str(j["id"]), str(j["name"]), deleted, now, j.json())
fun jamFromJ(j: J, now: Long, deleted: Boolean = false) = JamEntity(str(j["id"]), str(j["name"]), j.json(), deleted, now)
fun goalFromJ(j: J, now: Long, deleted: Boolean = false) = GoalEntity(str(j["id"]), str(j["name"]), j.json(), deleted, now)
fun billFromJ(j: J, now: Long, deleted: Boolean = false) = BillEntity(str(j["id"]), str(j["name"]), j.json(), deleted, now)
fun invFromJ(j: J, now: Long, deleted: Boolean = false) = InvEntity(str(j["id"]), str(j["name"]), j.json(), deleted, now)

// ---- من كيان إلى الموقع (J) ----
fun AccountEntity.toJ(): J = parseRaw(raw) ?: LinkedHashMap<String, Any?>().also {
    it["id"] = id; it["name"] = name; it["type"] = type; it["unit"] = unit; it["open"] = open; if (type == "gold") it["karat"] = karat; if (archived) it["arch"] = true; if (pinned) it["pin"] = true }
fun TxEntity.toJ(): J = parseRaw(raw) ?: TxJson.toJ(toCore() ?: Tx(id, TxType.OUT, ts, amt = amt)).also { it["t"] = type; it["u"] = updatedAt }
fun DebtEntity.toJ(): J = parseRaw(raw) ?: linkedMapOf("id" to id, "who" to who, "dir" to dir, "principal" to principal, "due" to due, "note" to note)
fun TrustEntity.toJ(): J = parseRaw(raw) ?: linkedMapOf("id" to id, "name" to name)
fun JamEntity.toJ(): J = parseRaw(raw) ?: linkedMapOf("id" to id, "name" to name)
fun GoalEntity.toJ(): J = parseRaw(raw) ?: linkedMapOf("id" to id, "name" to name)
fun BillEntity.toJ(): J = parseRaw(raw) ?: linkedMapOf("id" to id, "name" to name)
fun InvEntity.toJ(): J = parseRaw(raw) ?: linkedMapOf("id" to id, "name" to name)
