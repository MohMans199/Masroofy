package dev.masroofy.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AccountEntity::class, TxEntity::class, DebtEntity::class, TrustEntity::class, JamEntity::class, GoalEntity::class, BillEntity::class, InvEntity::class,
        BudgetEntity::class, RateEntity::class, TombEntity::class, CategoryEntity::class, SyncBaseEntity::class, ConflictEntity::class,
        AuditEntity::class, SyncOpEntity::class, SettingEntity::class],
    version = 2, exportSchema = true
)
abstract class MasroofyDb : RoomDatabase() {
    abstract fun accounts(): AccountDao
    abstract fun txs(): TxDao
    abstract fun debts(): DebtDao
    abstract fun trusts(): TrustDao
    abstract fun jams(): JamDao
    abstract fun goals(): GoalDao
    abstract fun bills(): BillDao
    abstract fun invs(): InvDao
    abstract fun budgets(): BudgetDao
    abstract fun rates(): RateDao
    abstract fun tombs(): TombDao
    abstract fun categories(): CategoryDao
    abstract fun syncBase(): SyncBaseDao
    abstract fun conflicts(): ConflictDao
    abstract fun audit(): AuditDao
    abstract fun sync(): SyncDao
    abstract fun settings(): SettingDao

    companion object {
        /** 1 → 2: أعمدة raw للجداول القديمة + جداول الجمعيات/الأهداف/الفواتير/الاستثمارات/الميزانيات/الأسعار/المحذوفات/أساس المزامنة/التعارضات. بدون حذف أي بيانات. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("accounts", "transactions", "debts", "trusts").forEach { db.execSQL("ALTER TABLE $it ADD COLUMN raw TEXT NOT NULL DEFAULT ''") }
                listOf("jams", "goals", "bills", "invs").forEach {
                    db.execSQL("CREATE TABLE IF NOT EXISTS $it (id TEXT NOT NULL, name TEXT NOT NULL, raw TEXT NOT NULL, deleted INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
                }
                db.execSQL("CREATE TABLE IF NOT EXISTS budgets (cat TEXT NOT NULL, amt REAL NOT NULL, PRIMARY KEY(cat))")
                db.execSQL("CREATE TABLE IF NOT EXISTS rates (`key` TEXT NOT NULL, value REAL NOT NULL, PRIMARY KEY(`key`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS tombstones (id TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS sync_base (id INTEGER NOT NULL, rev INTEGER NOT NULL, state TEXT NOT NULL, PRIMARY KEY(id))")
                db.execSQL("CREATE TABLE IF NOT EXISTS conflicts (cid TEXT NOT NULL, kind TEXT NOT NULL, `key` TEXT NOT NULL, itemId TEXT NOT NULL, `local` TEXT NOT NULL, remote TEXT NOT NULL, chosen TEXT NOT NULL, at INTEGER NOT NULL, resolved INTEGER NOT NULL, PRIMARY KEY(cid))")
                db.execSQL("DELETE FROM sync_queue")   // عمليات alpha القديمة كانت بصيغة مختلفة ومعمرش اتنفذت؛ بتتبني من جديد عند الربط
                // الحركات المحذوفة منطقيًا في النسخة القديمة تتحول لـtombstones عشان الحذف يتزامن
                db.execSQL("INSERT OR IGNORE INTO tombstones (id, at) SELECT id, updatedAt FROM transactions WHERE deleted=1")
            }
        }

        /** اسم ملف قاعدة البيانات: لكل (مالك الحساب، الملف الشخصي) قاعدة منفصلة = فصل فعلي لبيانات المستخدمين. */
        fun open(ctx: Context, fileName: String): MasroofyDb =
            Room.databaseBuilder(ctx.applicationContext, MasroofyDb::class.java, fileName).addMigrations(MIGRATION_1_2).build()
    }
}
