package dev.masroofy.core

import kotlin.math.abs

/**
 * العمليات المالية بصيغة الموقع: كل دالة بترجّع العنصر و/أو الحركة (J) المطابقة بالظبط لما بيعمله الموقع في openDebtForm / openTrustTx / openJamPay / openBillPay ...
 * الواجهة بتحفظها فقط. معزولة عن Android عشان تتختبر ويتأكد إن الحسابات (Ledger / Items) بتطلع زي الموقع بعد كل عملية.
 * acc فاضي أو "__out" = "خارج حساباتي / معايا" (مفيش أثر على أي رصيد).
 */
object Actions {
    const val OUT = "__out"

    /** تعديل حركة دخل/مصروف (نقي، بيستخدمه Repository.editTx): المبلغ/البند/الملاحظة؛ التاريخ ثابت. egp بيتناسب مع المبلغ، و u/h بنفس touchTx بتاع الموقع. */
    fun editTx(prev: J, amt: Double, cat: String, note: String, now: Long): MutableMap<String, Any?> {
        require(amt > 0) { "المبلغ لازم يكون أكبر من صفر" }
        require(prev["t"] == "in" || prev["t"] == "out") { "التعديل هنا للدخل والمصروف فقط" }
        val j = LinkedHashMap<String, Any?>(prev); val oa = WebSync.num(prev["amt"]); val oe = WebSync.num(prev["egp"])
        j["amt"] = amt; j["cat"] = cat; if (note.isBlank()) j.remove("note") else j["note"] = note.trim()
        if (oa > 0 && oe > 0) j["egp"] = amt * oe / oa
        return TxJson.touch(j, prev, now)
    }
    data class Result(val item: MutableMap<String, Any?>? = null, val tx: MutableMap<String, Any?>? = null)

    private fun accOf(a: String?) = if (a.isNullOrBlank() || a == OUT) "" else a
    private fun tx(t: String, sg: Int, amt: Double, acc: String, ref: String, note: String, ts: String, vararg extra: Pair<String, Any?>): MutableMap<String, Any?> {
        val m = LinkedHashMap<String, Any?>(); m["t"] = t; m["ts"] = ts; val a = accOf(acc); if (a.isNotEmpty()) m["acc"] = a
        m["amt"] = amt; m["sg"] = sg; if (ref.isNotEmpty()) m["ref"] = ref; m["note"] = note
        extra.forEach { (k, v) -> if (v != null && v != "") m[k] = v }; return m
    }

    // ---------- الديون ----------
    fun debtError(who: String, principal: Double, accChosen: Boolean, isNew: Boolean): String? =
        if (who.isBlank()) "اكتب اسم الشخص" else if (!(principal > 0)) "اكتب المبلغ" else if (isNew && !accChosen) "اختار الحساب، أو \"خارج حساباتي\" لو الفلوس ما مرّتش على حساب" else null
    fun newDebt(id: String, who: String, dir: String, principal: Double, acc: String, due: String, note: String, ts: String): Result {
        val d = linkedMapOf<String, Any?>("id" to id, "who" to who.trim(), "dir" to dir, "principal" to principal, "ts" to ts, "due" to due, "note" to note.trim())
        val t = if (accOf(acc).isNotEmpty()) tx("dnew", if (dir == "forMe") -1 else 1, principal, acc, id, if (dir == "forMe") "سلفة" else "استلاف", ts) else null
        return Result(d, t)
    }
    fun debtPayError(left: Double, amt: Double, accChosen: Boolean) = if (!(amt > 0)) "اكتب المبلغ" else if (amt > left + 0.5) "المبلغ أكبر من المتبقي (${f(left)})" else if (!accChosen) "اختار الحساب، أو الخيار الصريح لو ما مرّش على حساب" else null
    fun debtPay(d: J, amt: Double, acc: String, ts: String, note: String) = Result(tx = tx("dpay", if (d["dir"] == "forMe") 1 else -1, amt, acc, d["id"].toString(), note.trim(), ts))

    // ---------- الأمانات ----------
    fun newTrust(id: String, name: String, owner: String, purpose: String, amt: Double, acc: String, ts: String): Result =
        Result(linkedMapOf("id" to id, "name" to name.trim(), "owner" to owner.trim(), "purpose" to purpose.trim(), "ts" to ts, "closed" to false),
            if (amt > 0) tx("tin", 1, amt, acc, id, "استلام", ts) else null)
    /** mode: in | spend | return | borrow | refill */
    fun trustTxError(st: Ledger.TrustStats, mode: String, amt: Double): String? {
        if (!(amt > 0)) return "اكتب المبلغ"
        if ((mode == "spend" || mode == "return") && amt > st.physical + 0.5) return "المبلغ أكبر من الموجود فعلًا في الأمانة (${f(maxOf(0.0, st.physical))})" + (if (st.borrowed > 0) ". سحبت ${f(st.borrowed)} لنفسك ولازم ترجّعهم الأول." else "")
        if (mode == "borrow" && amt > st.physical + 0.5) return "المبلغ أكبر من الموجود فعلًا في الأمانة (${f(maxOf(0.0, st.physical))})"
        if (mode == "refill" && amt > st.borrowed + 0.5) return "اللي سحبته (${f(st.borrowed)}) أقل من المبلغ ده"
        return null
    }
    fun trustTx(trustId: String, mode: String, amt: Double, acc: String, to: String, from: String, note: String, ts: String): Result = Result(tx = when (mode) {
        "in" -> tx("tin", 1, amt, acc, trustId, note.trim(), ts)
        "refill" -> tx("tin", 1, amt, acc, trustId, note.trim(), ts, "kind" to "refill", "from" to accOf(from))
        else -> tx("tout", -1, amt, acc, trustId, note.trim(), ts, "kind" to mode, "to" to (if (mode == "borrow") accOf(to) else ""))
    })

    // ---------- الجمعيات ----------
    fun jamError(name: String, monthly: Double, months: Double, start: String, myTurn: Double): String? =
        if (name.isBlank()) "اكتب اسم الجمعية" else if (!(monthly > 0)) "اكتب القسط الشهري" else if (!(months >= 1)) "اكتب عدد الشهور" else if (!Regex("\\d{4}-\\d{2}").matches(start)) "اكتب أول شهر بصيغة 2026-05"
        else if (!(myTurn >= 1 && myTurn <= months)) "دورك لازم يكون بين 1 و ${months.toInt()}" else null
    fun jamItem(id: String?, name: String, monthly: Double, months: Double, start: String, payDay: Double, myTurn: Double, payoutDay: Double, payout: Double, note: String): MutableMap<String, Any?> {
        val m = LinkedHashMap<String, Any?>(); if (id != null) m["id"] = id
        fun day(x: Double, fb: Double) = Math.min(31, Math.max(1, Math.round(if (x != 0.0) x else if (fb != 0.0) fb else 1.0).toInt()))
        m["name"] = name.trim(); m["monthly"] = monthly; m["months"] = Math.round(months).toInt(); m["start"] = start; m["payDay"] = day(payDay, 1.0)
        m["myTurn"] = Math.round(myTurn).toInt(); m["payoutDay"] = day(payoutDay, payDay); m["payout"] = payout; m["note"] = note.trim(); return m
    }
    fun jamPay(jamId: String, i: Int, amt: Double, acc: String, ts: String) = Result(tx = tx("jpay", -1, amt, acc, jamId, "", ts, "idx" to i))
    fun jamGet(jamId: String, amt: Double, acc: String, ts: String) = Result(tx = tx("jget", 1, amt, acc, jamId, "", ts))

    // ---------- الأقساط والفواتير ----------
    fun billItem(id: String?, name: String, amt: Double, day: Double, months: Double, start: String, cat: String): MutableMap<String, Any?> {
        val m = LinkedHashMap<String, Any?>(); if (id != null) m["id"] = id
        m["name"] = name.trim(); m["amt"] = amt; m["day"] = Math.min(31, Math.max(1, Math.round(if (day != 0.0) day else 1.0).toInt())); m["months"] = Math.round(months).toInt(); m["start"] = start; m["cat"] = cat; return m
    }
    fun billPay(b: J, mk: String, amt: Double, acc: String, ts: String) = Result(tx = tx("out", -1, amt, acc, b["id"].toString(), b["name"]?.toString() ?: "", ts, "egp" to amt, "cat" to ((b["cat"] as? String)?.ifBlank { null } ?: "أقساط"), "mk" to mk))

    // ---------- الأهداف ----------
    fun newGoal(id: String, name: String, target: Double, deadline: String): MutableMap<String, Any?> = linkedMapOf("id" to id, "name" to name.trim(), "target" to target, "deadline" to deadline, "adds" to ArrayList<Any?>())
    fun goalAdd(g: J, amt: Double, note: String, ts: String): MutableMap<String, Any?> {
        val m = LinkedHashMap(g); val adds = ArrayList<Any?>((g["adds"] as? List<*>) ?: emptyList<Any?>()); adds += linkedMapOf("ts" to ts, "amt" to amt, "note" to note.trim()); m["adds"] = adds; return m
    }

    // ---------- الاستثمارات ----------
    fun newInv(id: String, name: String, kind: String, cost: Double, value: Double, acc: String, ts: String) =
        Result(linkedMapOf("id" to id, "name" to name.trim(), "kind" to kind, "cost" to cost, "value" to (if (value != 0.0) value else cost), "ts" to ts, "vts" to ts, "sold" to false),
            if (accOf(acc).isNotEmpty()) tx("iout", -1, cost, acc, id, name.trim(), ts) else null)
    fun editInv(i: J, name: String, kind: String, cost: Double, value: Double, ts: String): MutableMap<String, Any?> {
        val m = LinkedHashMap(i); m["name"] = name.trim(); m["kind"] = kind; m["cost"] = cost; m["value"] = if (value != 0.0) value else cost; m["vts"] = ts; return m
    }
    fun sellInv(i: J, proceeds: Double, acc: String, ts: String): Result {
        val m = LinkedHashMap(i); m["sold"] = true; m["proceeds"] = proceeds
        return Result(m, tx("iin", 1, proceeds, acc, i["id"].toString(), i["name"]?.toString() ?: "", ts))
    }

    // ---------- جرد الحساب ----------
    /** فرق الجرد: الفعلي − المسجل. null لو مظبوط. */
    fun recon(accId: String, recorded: Double, actual: Double, egpPerUnit: Double, ts: String): MutableMap<String, Any?>? {
        val diff = Math.round((actual - recorded) * 1000) / 1000.0; if (abs(diff) < 0.001) return null
        val m = LinkedHashMap<String, Any?>(); m["t"] = "adj"; m["ts"] = ts; m["acc"] = accId; m["amt"] = abs(diff); m["sg"] = if (diff > 0) 1 else -1
        m["egp"] = abs(diff) * egpPerUnit; m["reason"] = "جرد فعلي"; m["note"] = "جرد: الفعلي ${f(actual)}"; return m
    }
    private fun f(x: Double) = if (abs(x - Math.round(x)) < 0.005) String.format(java.util.Locale.US, "%,d", Math.round(x)) else String.format(java.util.Locale.US, "%,.2f", x)
}
