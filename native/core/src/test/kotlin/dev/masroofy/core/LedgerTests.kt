package dev.masroofy.core

var passed = 0; var failed = 0
fun check(name: String, cond: Boolean, detail: String = "") { if (cond) { passed++; println("PASS $name") } else { failed++; println("FAIL $name $detail") } }
fun near(a: Double, b: Double) = kotlin.math.abs(a - b) < 0.0005

fun main() {
    // أسعار حقيقية: مفيش سعر = 0 (مش 1)، والذهب بالعيار، والتقييم للأصول الحالية فقط
    run {
        val usdA = Account("u", "دولار", AccountType.BANK, open = 100.0, unit = "USD"); val gold = Account("g", "دهب", AccountType.GOLD, open = 5.0, unit = "g", karat = 21)
        val cashA = Account("c", "كاش", AccountType.CASH, open = 1000.0)
        val none = Ledger(listOf(cashA, usdA, gold), emptyList())
        check("R1 بدون سعر: الدولار والذهب = 0 مش 1", near(none.valueEgp(usdA), 0.0) && near(none.valueEgp(gold), 0.0) && near(none.holdTotal(), 1000.0))
        val r = Rates.fromState(mapOf("ts" to 1000.0, "src" to "t", "usd" to 50.0, "gold24" to 4800.0))
        val l = Ledger(listOf(cashA, usdA, gold), emptyList(), priceBook = r)
        check("R2 دولار 100 × 50 = 5000", near(l.valueEgp(usdA), 5000.0))
        check("R3 ذهب 21 مشتق من 24: 5 × 4800×21/24 = 21000", near(l.valueEgp(gold), 21000.0) && near(l.holdTotal(), 1000.0) && near(l.goldGrams(), 5.0))
        check("R4 سعر عيار 21 المباشر أولى", near(Rates(mapOf("gold21" to 4000.0, "gold24" to 4800.0)).unitRate("g", 21), 4000.0))
        check("R5 gold قديم بيتحوّل لعيار 21", near(Rates.fromState(mapOf("gold" to 3900.0)).unitRate("g", 21), 3900.0))
        check("R6 حداثة السعر", r.isStale(1000L + 3 * 86_400_000L) && !r.isStale(1000L + 3600_000L) && Rates.EMPTY.isStale(5))
        val old = Ledger(listOf(cashA, usdA), listOf(Tx("x", TxType.OUT, "2026-01-01T10:00", acc = "u", amt = 10.0, egp = 480.0)), priceBook = r)
        check("R7 المعاملة القديمة محتفظة بسعرها egp", near(old.flow().expense, 480.0))
    }
    val cash = Account("c", "كاش", AccountType.CASH, open = 1000.0)
    val bank = Account("b", "بنك", AccountType.BANK, open = 5000.0)
    val usd = Account("u", "دولار", AccountType.BANK, open = 100.0, unit = "USD")
    val mom = Account("m", "ماما", AccountType.WITHP, open = 0.0)
    val accs = listOf(cash, bank, usd, mom)
    fun L(vararg t: Tx, debts: List<Debt> = emptyList(), trusts: List<Trust> = emptyList()) = Ledger(accs, t.toList(), debts, trusts, Rates(mapOf("usd" to 1.0)))   // 1 دولار = 1 جنيه هنا لتسهيل الحساب؛ اختبارات الأسعار الحقيقية R1..R6

    // تحويل لا يُحسب دخلًا ولا مصروفًا
    val mv = Tx("1", TxType.MOVE, "2026-01-01T10:00", acc = "b", to = "c", amt = 500.0)
    var l = L(mv)
    check("T1 transfer moves balances", near(l.balance(bank), 4500.0) && near(l.balance(cash), 1500.0))
    check("T2 transfer is not income/expense", l.flow().income == 0.0 && l.flow().expense == 0.0)
    check("T3 transfer keeps total", near(l.holdTotal(), L().holdTotal()))

    // تحويل بعملتين: amt2
    l = L(Tx("2", TxType.MOVE, "2026-01-01T10:00", acc = "b", to = "u", amt = 1550.0, amt2 = 50.0))
    check("T4 cross-currency uses amt2", near(l.balance(usd), 150.0) && near(l.balance(bank), 3450.0))

    // دخل ومصروف ونسبة الادخار
    l = L(Tx("3", TxType.IN, "2026-01-02T09:00", acc = "c", amt = 2000.0, egp = 2000.0, cat = "شغل"),
          Tx("4", TxType.OUT, "2026-01-03T09:00", acc = "c", amt = 500.0, egp = 500.0, cat = "أكل"))
    check("T5 flow", near(l.flow().income, 2000.0) && near(l.flow().expense, 500.0) && l.flow().savingPct == 75)
    check("T6 balance", near(l.balance(cash), 2500.0))

    // تسوية رصيد: تغيّر الرصيد ولا تدخل في الدخل والمصروف
    l = L(Tx("5", TxType.ADJ, "2026-01-04T09:00", acc = "c", amt = 30.0, sg = -1, reason = "جرد", egp = 30.0))
    check("T7 adjustment excluded from flow", near(l.balance(cash), 970.0) && l.flow().expense == 0.0)

    // أموال لدى الغير: أصل، لا سيولة
    l = L(Tx("6", TxType.MOVE, "2026-01-05T09:00", acc = "c", to = "m", amt = 400.0))
    check("T8 withp counts in total not liquid", near(l.balance(mom), 400.0) && near(l.heldWithOthers(), 400.0) && near(l.liquidAll(), 5700.0) && near(l.holdTotal(), 6000.0) && near(l.goldGrams(), 0.0))
    check("T9 net worth unchanged by moving to withp", near(l.netWorth(), L().netWorth()))

    // دين: سلفة ثم تحصيل جزئي في حساب
    val d = Debt("d1", "أحمد", DebtDir.FOR_ME, 1000.0)
    l = L(Tx("7", TxType.DEBT_NEW, "2026-01-06T09:00", acc = "c", amt = 1000.0, sg = -1, ref = "d1"),
          Tx("8", TxType.DEBT_PAY, "2026-01-10T09:00", acc = "b", amt = 300.0, sg = 1, ref = "d1"), debts = listOf(d))
    check("T10 debt partial collect lands in chosen account", near(l.balance(bank), 5300.0) && near(l.balance(cash), 0.0))
    check("T11 debt remaining", near(l.debtStats(d).left, 700.0) && near(l.debtStats(d).paid, 300.0))
    check("T12 debt not expense/income", l.flow().income == 0.0 && l.flow().expense == 0.0)
    check("T13 loan+partial collect keeps net worth (cash->owed)", near(l.netWorth(), L().netWorth()))

    // تحصيل خارج حساباتي: لا يغيّر أرصدة
    l = L(Tx("9", TxType.DEBT_PAY, "2026-01-10T09:00", acc = "", amt = 100.0, sg = 1, ref = "d1"), debts = listOf(d))
    check("T14 debt paid outside accounts leaves balances", near(l.balance(cash), 1000.0) && near(l.debtStats(d).left, 900.0))

    // أمانة: داخل حساب تُخصم من السيولة المتاحة وليست ثروة
    val tr = Trust("t1", "تبرعات")
    l = L(Tx("10", TxType.TRUST_IN, "2026-01-07T09:00", acc = "b", amt = 800.0, sg = 1, ref = "t1"), trusts = listOf(tr))
    check("T15 trust in bank reduces liquid mine", near(l.liquidAll() - l.liquidMine(), 800.0))
    check("T16 trust not counted in net worth", near(l.netWorth(), L().netWorth()))
    check("T17 trust stats", near(l.trustStats(tr).left, 800.0))
    l = L(Tx("11", TxType.TRUST_IN, "2026-01-07T09:00", acc = "b", amt = 800.0, sg = 1, ref = "t1"),
          Tx("12", TxType.TRUST_OUT, "2026-01-08T09:00", acc = "b", amt = 300.0, sg = -1, ref = "t1", kind = "borrow", to = "c"), trusts = listOf(tr))
    check("T18 trust borrow moves to cash, tracked", near(l.balance(bank), 5500.0) && near(l.balance(cash), 1300.0) && near(l.trustStats(tr).borrowed, 300.0))

    // كشف حساب والرصيد بعد كل حركة
    l = L(Tx("13", TxType.IN, "2026-02-01T09:00", acc = "c", amt = 100.0, egp = 100.0),
          Tx("14", TxType.OUT, "2026-02-02T09:00", acc = "c", amt = 40.0, egp = 40.0))
    val st = l.statement(cash)
    check("T19 statement running balance", st.size == 2 && near(st[0].balanceAfter, 1100.0) && near(st[1].balanceAfter, 1060.0))
    check("T20 totals in/out", near(l.totalIn(cash), 100.0) && near(l.totalOut(cash), 40.0))
    check("T21 csv has bom and rows", l.statementCsv(cash).startsWith("﻿") && l.statementCsv(cash).lines().size == 5)

    // حركة محذوفة لا تؤثر
    l = L(Tx("15", TxType.OUT, "2026-02-03T09:00", acc = "c", amt = 999.0, egp = 999.0, deleted = true))
    check("T22 deleted tx ignored", near(l.balance(cash), 1000.0))

    // معاينة الأثر قبل التأكيد
    val p = L().preview(Tx("16", TxType.MOVE, "x", acc = "b", to = "c", amt = 200.0))
    check("T23 preview before/after", p.size == 2 && p.any { it.first.id == "b" && near(it.second, 5000.0) && near(it.third, 4800.0) })

    // تماثل: مجموع الحركات = الرصيد النهائي (كشف الحساب)
    check("T24 statement last == balance", near(L(mv).statement(bank).last().balanceAfter, L(mv).balance(bank)))

    cloudTests { n, c -> check(n, c) }
    syncTests { n, c -> check(n, c) }
    backupTests { n, c -> check(n, c) }
    // الأمانة المخلّصة: بتتأرشف لما رصيدها يوصل صفر، ومش بتتأرشف وهي فيها سلفة معلقة
    run {
        val t1 = Trust("tr1", "تبرعات")
        val open = L(Tx("x1", TxType.TRUST_IN, "2026-12-01T10:00", amt = 1000.0, ref = "tr1"), trusts = listOf(t1))
        check("A1 open trust is not settled", !open.trustSettled("tr1") && near(open.trustStats(t1).left, 1000.0))
        val done = L(Tx("x2", TxType.TRUST_IN, "2026-12-01T10:00", amt = 1000.0, ref = "tr1"),
                     Tx("x3", TxType.TRUST_OUT, "2026-12-02T10:00", amt = 400.0, kind = "spend", ref = "tr1"),
                     Tx("x4", TxType.TRUST_OUT, "2026-12-03T10:00", amt = 600.0, kind = "return", ref = "tr1"), trusts = listOf(t1))
        check("A2 spent + returned to zero = settled", done.trustSettled("tr1") && near(done.trustStats(t1).left, 0.0))
        check("A3 closed-at = last movement date", done.trustClosedAt("tr1") == "2026-12-03T10:00")
        val borrowed = L(Tx("x5", TxType.TRUST_IN, "2026-12-01T10:00", amt = 1000.0, ref = "tr1"),
                         Tx("x6", TxType.TRUST_OUT, "2026-12-02T10:00", amt = 1000.0, kind = "borrow", ref = "tr1"), trusts = listOf(t1))
        check("A4 borrowed from it keeps it out of the archive", !borrowed.trustSettled("tr1") && near(borrowed.trustStats(t1).borrowed, 1000.0))
        val none = L(trusts = listOf(Trust("tr2", "فاضية")))
        check("A5 a trust with no money is not settled", !none.trustSettled("tr2") && none.trustClosedAt("tr2") == "")
    }
    println("\nRESULT: $passed passed, $failed failed")
    if (failed > 0) System.exit(1)
}

/* ===== استيراد مستندات Firestore (نسخة الويب) ===== */
fun cloudTests(chk: (String, Boolean) -> Unit) {
    val docs = mapOf(
        "state" to mapOf("accounts" to listOf(
            mapOf("id" to "a1", "name" to "كاش", "type" to "cash", "open" to 100L),
            mapOf("id" to "a2", "name" to "دولار", "type" to "usd", "open" to 50.5, "arch" to true),
            mapOf("id" to "a3", "name" to "عند ماما", "type" to "withp", "open" to 0L)),
            "debts" to listOf(mapOf("id" to "d1", "who" to "أحمد", "dir" to "forMe", "principal" to 1000L)),
            "trusts" to listOf(mapOf("id" to "r1", "name" to "تبرعات")),
            "cats" to mapOf("out" to listOf("طعام"), "in" to listOf("راتب")), "tomb" to listOf("x9")),
        "m-2026-11" to mapOf("txs" to listOf(
            mapOf("id" to "t1", "t" to "in", "ts" to "2026-11-02T10:00", "acc" to "a1", "amt" to 500L, "egp" to 500L),
            mapOf("id" to "t2", "t" to "move", "ts" to "2026-11-03T10:00", "acc" to "a1", "to" to "a3", "amt" to 200L),
            mapOf("id" to "x9", "t" to "out", "ts" to "2026-11-04T10:00", "acc" to "a1", "amt" to 999L),
            mapOf("id" to "bad", "t" to "weird", "amt" to 1L))),
        "m-2026-11-p2" to mapOf("txs" to listOf(mapOf("id" to "t3", "t" to "out", "ts" to "2026-11-05T09:00", "acc" to "a1", "amt" to 50L, "egp" to 50L))),
        "profiles" to mapOf("list" to listOf(mapOf("id" to "main", "name" to "حسابي"))))
    val im = CloudMapper.parse(docs)
    chk("C1 accounts parsed", im.accounts.size == 3 && im.accounts[1].type == AccountType.FX && im.accounts[1].unit == "USD" && im.accounts[1].archived)
    chk("C2 txs from all month parts, tombstone dropped", im.txs.map { it.id }.toSet() == setOf("t1", "t2", "t3", "bad"))
    // النوع المجهول بقى بيتحفظ باسم «حركة أخرى» بدل ما يختفي، ومن غير ما يأثر على أي رصيد
    chk("C3 unknown tx type kept as UNKNOWN, not skipped", im.txs.first { it.id == "bad" }.type == TxType.UNKNOWN && im.skippedTxs == 0)
    val l = Ledger(im.accounts, im.txs, im.debts, im.trusts)
    chk("C4 balance cash = 100+500-200-50", l.balance(im.accounts[0]) == 350.0)
    chk("C5 with-others holds 200, not liquid", l.heldWithOthers() == 200.0 && l.liquidAll() == 350.0)
    chk("C6 flow ignores transfer", l.flow().income == 500.0 && l.flow().expense == 50.0)
    chk("C7 cats, debt, trust", im.catsOut == listOf("طعام") && im.debts[0].dir == DebtDir.FOR_ME && im.trusts[0].name == "تبرعات")
    chk("C8 other profile prefix isolated", CloudMapper.parse(docs, "zz").accounts.isEmpty())
}

/* ===== دمج المزامنة ===== */
fun syncTests(chk: (String, Boolean) -> Unit) {
    fun tx(id: String, u: Long, amt: Double = 10.0, del: Boolean = false) = Tx(id, TxType.OUT, "2026-11-0${1 + (id.length % 5)}T10:00", acc = "a1", amt = amt, egp = amt, deleted = del, u = u)
    val a = tx("t1", 1); val b = tx("t2", 1)
    var r = SyncMerge.merge(listOf(a), listOf(b))
    chk("S1 union: each side gets the other", r.merged.size == 2 && r.toPush.map { it.id } == listOf("t1") && r.toPull.map { it.id } == listOf("t2"))
    r = SyncMerge.merge(listOf(tx("t1", 5, 99.0)), listOf(tx("t1", 3, 10.0)))
    chk("S2 newer edit wins and is pushed", r.merged.single().amt == 99.0 && r.toPush.size == 1 && r.toPull.isEmpty())
    r = SyncMerge.merge(listOf(tx("t1", 2)), listOf(tx("t1", 9, 10.0, del = true)))
    chk("S3 stale device cannot resurrect a deleted tx", r.merged.single().deleted && r.conflicts.isEmpty() && r.toPull.single().deleted)
    r = SyncMerge.merge(listOf(tx("t1", 2)), emptyList(), remoteTomb = setOf("t1"))
    chk("S4 cloud tombstone kills local copy", r.merged.single().deleted && r.toPush.isEmpty())
    r = SyncMerge.merge(listOf(tx("t1", 20)), listOf(tx("t1", 9, 10.0, del = true)))
    chk("S5 edit newer than delete is flagged as conflict", r.conflicts == listOf("t1") && !r.merged.single().deleted)
    val l = listOf(tx("t1", 4, 40.0), tx("t3", 1)); val c = listOf(tx("t1", 2, 20.0), tx("t2", 1, 5.0, del = true))
    val m1 = SyncMerge.merge(l, c).merged; val m2 = SyncMerge.merge(c, l).merged
    chk("S6 two devices converge to same result (order independent)", m1 == m2)
    chk("S7 idempotent: re-merging changes nothing", SyncMerge.merge(m1, m1).let { it.toPush.isEmpty() && it.toPull.isEmpty() } && SyncMerge.merge(m1, m1).merged == m1)
    chk("S8 retry after partial upload does not duplicate", SyncMerge.merge(m1, m1).merged.map { it.id }.distinct().size == m1.size)
    val many = (1..650).map { Tx("n$it", TxType.IN, "2026-11-01T10:00", acc = "a1", amt = 1.0, egp = 1.0) } + Tx("o1", TxType.OUT, "2026-10-05T10:00", acc = "a1", amt = 1.0, egp = 1.0)
    val docs = CloudWriter.monthDocs(many)
    chk("S9 month docs split with web naming", docs.keys.toList() == listOf("m-2026-10", "m-2026-11", "m-2026-11-p2", "m-2026-11-p3"))
    val back = CloudMapper.parse(docs + mapOf("state" to mapOf("accounts" to listOf(mapOf("id" to "a1", "name" to "x", "type" to "cash", "open" to 0)))))
    chk("S10 round trip through web format keeps all txs and u", back.txs.size == 651 && back.txs.first { it.id == "o1" }.type == TxType.OUT)
    chk("S11 deleted txs are not written to month docs", CloudWriter.monthDocs(listOf(tx("z", 1, 1.0, del = true))).isEmpty())
}

/* ===== فتح نسخة احتياطية مولَّدة بكود الويب (Node WebCrypto) ===== */
@Suppress("UNCHECKED_CAST")
fun backupTests(chk: (String, Boolean) -> Unit) {
    val f = java.io.File("core/src/test/resources/web_backup.json")
    if (!f.exists()) { chk("B0 fixture present", false); return }
    val fx = MiniJson.parse(f.readText()) as Map<String, Any?>
    val meta = fx["meta"] as Map<String, Any?>; val chunks = (fx["chunks"] as List<Any?>).map { it.toString() }; val pw = fx["password"].toString()
    val s = BackupReader.open(meta, chunks, pw)
    chk("B1 web-encrypted backup opens in Kotlin (PBKDF2+AES-GCM compatible)", s.profiles.size == 2 && s.data.getValue("main").accounts.size == 3)
    val m = s.data.getValue("main"); val l = Ledger(m.accounts, m.txs, m.debts, m.trusts)
    chk("B2 balances: bank 1000.5+500-200=1300.5, cash 100-30=70", near(l.balance(m.accounts[1]), 1300.5) && near(l.balance(m.accounts[0]), 70.0))
    chk("B3 unicode/escapes survive (quotes, newline, accents)", m.accounts[0].name == "كاش \"المحفظة\" é" && m.txs[0].note == "سطر\nتاني")
    chk("B4 second profile separate", s.data.getValue("p1").accounts.single().open == 5.0)
    chk("B5 wrong password is rejected", runCatching { BackupReader.open(meta, chunks, "غلط") }.exceptionOrNull()?.message?.contains("غلط") == true)
    chk("B6 corrupted chunk caught by checksum", runCatching { BackupReader.open(meta, listOf(chunks[0].replaceRange(0, 1, if (chunks[0][0] == 'A') "B" else "A")) + chunks.drop(1), pw) }.exceptionOrNull()?.message?.contains("البصمة") == true)
    chk("B7 missing chunk caught", runCatching { BackupReader.open(meta, chunks.dropLast(1), pw) }.exceptionOrNull()?.message?.contains("ناقصة") == true)
    chk("B8 debt+trust+withp in backup", m.debts.single().dir == DebtDir.FOR_ME && m.trusts.size == 1 && l.heldWithOthers() == 200.0)
}
