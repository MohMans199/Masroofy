package dev.masroofy.core

import java.time.LocalDate
private var pass = 0; private var fail = 0
private fun chk(n: String, ok: Boolean, d: () -> String = { "" }) { if (ok) pass++ else { fail++; println("FAIL $n ${d().take(300)}") } }

/** كل عملية بتتحوّل لحركة بصيغة الموقع، وبعدين بنقراها بـTxJson/Ledger/Items ونتأكد إن الأرصدة والمتبقي زي ما الموقع هيحسبهم. */
fun main() {
    val ts = "2026-12-05T10:00"; var n = 0
    val cash = Account("a1", "كاش", AccountType.CASH, 1000.0); val bank = Account("a2", "بنك", AccountType.BANK, 5000.0)
    val live = ArrayList<MutableMap<String, Any?>>()
    fun put(r: Actions.Result) { r.tx?.let { it["id"] = "x${n++}"; TxJson.touch(it, null, 1L); live += it } }
    fun ledger(debts: List<J> = emptyList(), trusts: List<J> = emptyList()) = Ledger(listOf(cash, bank), live.mapNotNull { TxJson.fromJ(it) },
        debts.map { Debt(it["id"].toString(), it["who"].toString(), if (it["dir"] == "forMe") DebtDir.FOR_ME else DebtDir.ON_ME, WebSync.num(it["principal"])) }, trusts.map { Trust(it["id"].toString(), it["name"].toString()) })

    // دين: سلّفت 300 من الكاش، واتحصّل 100 على البنك
    val d = Actions.newDebt("d1", " أحمد ", "forMe", 300.0, "a1", "2026-12-20", "", ts); put(d)
    var L = ledger(listOf(d.item!!))
    chk("D1 السلفة بتنقص الكاش", near(L.balance(cash), 700.0)); chk("D2 المتبقي للدين 300", near(L.debtStats(L.debts[0]).left, 300.0))
    put(Actions.debtPay(d.item!!, 100.0, "a2", ts, "")); L = ledger(listOf(d.item!!))
    chk("D3 التحصيل بيزود البنك", near(L.balance(bank), 5100.0)); chk("D4 المتبقي 200", near(L.debtStats(L.debts[0]).left, 200.0))
    chk("D5 تحقق: أكبر من المتبقي", Actions.debtPayError(200.0, 250.0, true) != null && Actions.debtPayError(200.0, 50.0, false) != null && Actions.debtPayError(200.0, 50.0, true) == null)
    val d2 = Actions.newDebt("d2", "محل", "onMe", 500.0, Actions.OUT, "", "", ts); put(d2)
    chk("D6 دين خارج الحسابات: مفيش حركة ولا تغيير رصيد", d2.tx == null && near(ledger(listOf(d.item!!, d2.item!!)).balance(cash), 700.0))
    chk("D7 عليّا 500 ينقص صافي الثروة", near(ledger(listOf(d2.item!!)).iOwe(), 500.0))

    // أمانة: استلام 1000 معايا (مش في حساب)، صرف 300، سحب لنفسي 200 للكاش، تحقق، رجّعت 200
    val t = Actions.newTrust("t1", "تبرعات", "شيخ", "مسجد", 1000.0, "", ts); put(t); val tr = listOf(t.item!!)
    var S = ledger(trusts = tr).trustStats(Trust("t1", "x"))
    chk("T1 استلام معايا: left 1000 aside 1000", near(S.left, 1000.0) && near(S.aside, 1000.0) && near(S.physical, 1000.0))
    chk("T2 الأمانة مش داخلة في الحسابات", near(ledger(trusts = tr).balance(cash), 700.0))
    put(Actions.trustTx("t1", "spend", 300.0, "", "", "", "اشتريت", ts)); S = ledger(trusts = tr).trustStats(Trust("t1", "x"))
    chk("T3 صرف: left 700 spent 300", near(S.left, 700.0) && near(S.spent, 300.0))
    put(Actions.trustTx("t1", "borrow", 200.0, "", "a1", "", "", ts)); L = ledger(trusts = tr); S = L.trustStats(Trust("t1", "x"))
    chk("T4 سحب لنفسي: borrowed 200، physical 500، الكاش +200", near(S.borrowed, 200.0) && near(S.physical, 500.0) && near(L.balance(cash), 900.0))
    chk("T5 تحقق: صرف أكتر من الموجود", Actions.trustTxError(S, "spend", 600.0) != null && Actions.trustTxError(S, "spend", 500.0) == null && Actions.trustTxError(S, "refill", 300.0) != null && Actions.trustTxError(S, "refill", 200.0) == null)
    put(Actions.trustTx("t1", "refill", 200.0, "", "", "a1", "", ts)); L = ledger(trusts = tr); S = L.trustStats(Trust("t1", "x"))
    chk("T6 رجّعت: borrowed 0 والكاش رجع 700", near(S.borrowed, 0.0) && near(L.balance(cash), 700.0))
    put(Actions.trustTx("t1", "return", 700.0, "", "", "", "", ts)); S = ledger(trusts = tr).trustStats(Trust("t1", "x"))
    chk("T7 سلّمت الباقي: left 0", near(S.left, 0.0) && near(S.ret, 700.0))

    // جمعية: 500 × 4 شهور، دوري 2، دفعت قسطين وقبضت
    val jam = Actions.jamItem("j1", "جمعية", 500.0, 4.0, "2026-11", 5.0, 2.0, 0.0, 0.0, ""); chk("J1 يوم القبض = يوم الدفع", jam["payoutDay"] == 5 && jam["months"] == 4)
    put(Actions.jamPay("j1", 1, 500.0, "a1", ts)); put(Actions.jamPay("j1", 2, 500.0, "a1", ts))
    var txs: List<J> = live.toList(); var js = Items.jamStats(jam, txs)
    chk("J2 دفعت 2: np=2 paid=1000 leftToPay=1000 payout=2000", js.np == 2 && near(js.paid, 1000.0) && near(js.leftToPay, 1000.0) && near(js.payout, 2000.0) && !js.received)
    chk("J3 قبل القبض الجمعية أصل: +1000", near(Items.jamNet(jam, txs), 1000.0))
    put(Actions.jamGet("j1", 2000.0, "a2", ts)); txs = live.toList()
    chk("J4 بعد القبض: التزام −1000", near(Items.jamNet(jam, txs), -1000.0) && Items.jamStats(jam, txs).received)
    chk("J5 تحقق الجمعية", Actions.jamError("", 1.0, 1.0, "2026-01", 1.0) != null && Actions.jamError("ج", 100.0, 10.0, "2026-01", 11.0) != null && Actions.jamError("ج", 100.0, 10.0, "2026-01", 10.0) == null)

    // قسط شهري: دفع شهر 2026-12 بيخلّي billNext يتخطاه
    val bill = Actions.billItem("b1", "إنترنت", 300.0, 10.0, 0.0, "2026-12", "فواتير"); val today = LocalDate.of(2026, 12, 5)
    val nx = Items.billNext(bill, live.toList(), today)!!; chk("B1 أول قسط 2026-12", nx.mk == "2026-12")
    put(Actions.billPay(bill, nx.mk, 300.0, "a1", ts)); L = ledger()
    chk("B2 دفع القسط: مصروف يخصم من الكاش ويتحسب في المصروف", near(L.balance(cash), -600.0))
    chk("B3 القسط الجاي 2027-01", Items.billNext(bill, live.toList(), today)!!.mk == "2027-01")
    chk("B4 حركة القسط فيها cat و mk", live.last()["cat"] == "فواتير" && live.last()["mk"] == "2026-12" && live.last()["t"] == "out")

    // هدف
    var g = Actions.newGoal("g1", "لابتوب", 10000.0, "2027-06-01"); g = Actions.goalAdd(g, 2500.0, "", ts); g = Actions.goalAdd(g, -500.0, "سحب", ts)
    chk("G1 المدخر 2000 والمتبقي 8000", near(Items.goalStats(g, today).saved, 2000.0) && near(Items.goalStats(g, today).left, 8000.0))

    // استثمار
    val inv = Actions.newInv("i1", "شهادة", "cert", 1000.0, 0.0, "a2", ts); put(inv)
    chk("I1 الشراء بيخصم من البنك، والقيمة الافتراضية = التكلفة", inv.item!!["value"] == 1000.0 && near(ledger().balance(bank), 5100.0 - 1000.0 + 0.0 + 2000.0 - 0.0))
    val sold = Actions.sellInv(inv.item!!, 1200.0, "a2", ts); put(sold)
    chk("I2 البيع: sold=true، والقيمة خرجت من قيمة الاستثمارات", sold.item!!["sold"] == true && Items.invValue(listOf(sold.item!!)) == 0.0)

    // جرد
    val rec = ledger().balance(cash); val adj = Actions.recon("a1", rec, rec + 50.0, 1.0, ts)!!; put(Actions.Result(tx = adj))
    chk("R1 فرق الجرد +50 بيتسجل adj وبيظبط الرصيد", adj["t"] == "adj" && adj["sg"] == 1 && near(ledger().balance(cash), rec + 50.0))
    chk("R2 مظبوط = لا حركة", Actions.recon("a1", rec + 50.0, rec + 50.0, 1.0, ts) == null)

    // كل حركة نكتبها لازم الموقع يقراها (نفس CloudMapper)
    val im = CloudMapper.parse(mapOf("state" to mapOf("accounts" to emptyList<Any?>()), "m-2026-12" to mapOf("txs" to live.toList())))
    chk("X1 CloudMapper بيقرا كل الحركات اللي كتبناها", im.txs.size == live.size)
    println("Actions: pass=$pass fail=$fail"); if (fail > 0) System.exit(1)
}
