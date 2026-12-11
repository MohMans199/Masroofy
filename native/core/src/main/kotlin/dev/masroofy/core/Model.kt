package dev.masroofy.core

/** نوع الحساب. liquid = سيولة متاحة (كاش/بنك/محفظة). WITHP = أموال لدى الغير (أصل غير سائل). */
enum class AccountType(val key: String, val liquid: Boolean, val unit: String) {
    CASH("cash", true, "EGP"), BANK("bank", true, "EGP"), WALLET("wallet", true, "EGP"),
    GOLD("gold", false, "g"), FX("fx", false, "USD"), WITHP("withp", false, "EGP"), OTHER("other", false, "EGP");
    companion object { fun of(k: String?) = values().firstOrNull { it.key == k } ?: OTHER }
}

/** أنواع الحركات كما في 1.6.1 (الحقل t). */
enum class TxType(val key: String) {
    IN("in"), OUT("out"), MOVE("move"), ADJ("adj"),
    TRUST_IN("tin"), TRUST_OUT("tout"),
    DEBT_NEW("dnew"), DEBT_PAY("dpay"),
    JAM_PAY("jpay"), JAM_GET("jget"),
    INV_OUT("iout"), INV_IN("iin"),
    /** نوع مش معروف (بيانات قديمة أو من نسخة أحدث): يظهر في القوائم باسم «حركة أخرى» ومش بيأثر على أي رصيد. */
    UNKNOWN("unknown");
    companion object { fun of(k: String?) = values().firstOrNull { it.key == k } }
}

data class Account(
    val id: String, val name: String, val type: AccountType,
    val open: Double = 0.0, val unit: String = type.unit, val karat: Int = 21,
    val archived: Boolean = false, val pinned: Boolean = false, val ord: Int = 0
)

/**
 * حركة مالية. acc/to فاضيين = "خارج حساباتي".
 * sg: +1 داخل، -1 خارج. amt2: المبلغ الداخل عند اختلاف العملة في التحويل.
 * kind: borrow / refill / return ... (للأمانات). ref: معرّف الدين/الأمانة/الجمعية.
 */
data class Tx(
    val id: String, val type: TxType, val ts: String,
    val acc: String = "", val to: String = "", val from: String = "",
    val amt: Double = 0.0, val amt2: Double? = null,
    val sg: Int? = null, val kind: String = "", val ref: String = "",
    val cat: String = "", val note: String = "", val reason: String = "",
    val egp: Double = 0.0, val deleted: Boolean = false, val u: Long = 0
) {
    /** الإشارة: المخزنة أولًا، وإلا الافتراضي حسب النوع (أمانة مستلمة/قبض جمعية/بيع استثمار داخل، والباقي خارج). */
    val sign: Int get() = sg ?: when (type) {
        TxType.IN, TxType.TRUST_IN, TxType.JAM_GET, TxType.INV_IN -> 1
        TxType.UNKNOWN -> 0
        else -> -1
    }
}

enum class DebtDir { FOR_ME, ON_ME }
data class Debt(val id: String, val who: String, val dir: DebtDir, val principal: Double, val due: String = "")
data class Trust(val id: String, val name: String)
