package dev.masroofy.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * كل جدول عنده: أعمدة مكتوبة (للاستعلام والواجهة) + raw = العنصر الأصلي بصيغة الموقع JSON (مصدر الحقيقة للمزامنة، بيحفظ أي حقول إضافية).
 * deleted = حذف منطقي. الرصيد مش مخزّن: بيتحسب من الافتتاحي + الحركات.
 */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String, val name: String, val type: String, val open: Double = 0.0,
    val unit: String = "EGP", val karat: Int = 21, val archived: Boolean = false, val pinned: Boolean = false,
    val ord: Int = 0, val deleted: Boolean = false, val updatedAt: Long = 0, val raw: String = ""
)

@Entity(tableName = "transactions", indices = [Index("acc"), Index("toAcc"), Index("ts"), Index("ref")])
data class TxEntity(
    @PrimaryKey val id: String, val type: String, val ts: String,
    val acc: String = "", val toAcc: String = "", val fromAcc: String = "",
    val amt: Double = 0.0, val amt2: Double? = null, val sg: Int? = null,
    val kind: String = "", val ref: String = "", val cat: String = "", val note: String = "", val reason: String = "",
    val egp: Double = 0.0, val deleted: Boolean = false, val updatedAt: Long = 0, val version: Int = 1, val deviceId: String = "", val raw: String = ""
)

@Entity(tableName = "debts")
data class DebtEntity(
    @PrimaryKey val id: String, val who: String, val dir: String, val principal: Double,
    val due: String = "", val note: String = "", val deleted: Boolean = false, val updatedAt: Long = 0, val raw: String = ""
)

@Entity(tableName = "trusts")
data class TrustEntity(@PrimaryKey val id: String, val name: String, val deleted: Boolean = false, val updatedAt: Long = 0, val raw: String = "")

/** جمعيات / أهداف / فواتير وأقساط / استثمارات: id + الاسم + raw (كل الحقول بصيغة الموقع). */
@Entity(tableName = "jams") data class JamEntity(@PrimaryKey val id: String, val name: String, val raw: String, val deleted: Boolean = false, val updatedAt: Long = 0)
@Entity(tableName = "goals") data class GoalEntity(@PrimaryKey val id: String, val name: String, val raw: String, val deleted: Boolean = false, val updatedAt: Long = 0)
@Entity(tableName = "bills") data class BillEntity(@PrimaryKey val id: String, val name: String, val raw: String, val deleted: Boolean = false, val updatedAt: Long = 0)
@Entity(tableName = "invs") data class InvEntity(@PrimaryKey val id: String, val name: String, val raw: String, val deleted: Boolean = false, val updatedAt: Long = 0)

@Entity(tableName = "budgets") data class BudgetEntity(@PrimaryKey val cat: String, val amt: Double)
/** أسعار الوحدات مقابل الجنيه (gold24, gold21, gold18, goldPound, usd, eur, sar, ...) + المفتاح "ts" لوقت آخر تحديث. */
@Entity(tableName = "rates") data class RateEntity(@PrimaryKey val key: String, val value: Double)
/** معرّفات الحركات المحذوفة نهائيًا (tombstones): بتمنع رجوعها من جهاز قديم. */
@Entity(tableName = "tombstones") data class TombEntity(@PrimaryKey val id: String, val at: Long = 0)

@Entity(tableName = "categories", primaryKeys = ["kind", "name"])
data class CategoryEntity(val kind: String, val name: String, val ord: Int = 0, val hidden: Boolean = false)

/** آخر نسخة متزامنة من مستند state (للدمج الثلاثي). */
@Entity(tableName = "sync_base") data class SyncBaseEntity(@PrimaryKey val id: Int = 1, val rev: Long, val state: String)

@Entity(tableName = "conflicts")
data class ConflictEntity(@PrimaryKey val cid: String, val kind: String, val key: String, val itemId: String, val local: String, val remote: String,
                          val chosen: String = "", val at: Long = 0, val resolved: Boolean = false)

@Entity(tableName = "audit_logs", indices = [Index("at")])
data class AuditEntity(
    @PrimaryKey val id: String, val at: Long, val action: String, val entity: String, val entityId: String, val detail: String = ""
)

/** طابور المزامنة. docKey فريد (profiles | state | m-YYYY-MM): نفس المستند يتحدّث بدل ما يتكرر، وseq بيتجدد مع كل تعديل (ده ختم العملية). */
@Entity(tableName = "sync_queue", indices = [Index(value = ["docKey"], unique = true)])
data class SyncOpEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0, val docKey: String, val op: String, val payload: String,
    val status: String = "pending", val attempts: Int = 0, val createdAt: Long = 0
)

@Entity(tableName = "settings")
data class SettingEntity(@PrimaryKey val key: String, val value: String)
