package dev.masroofy.app.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao interface AccountDao {
    @Query("SELECT * FROM accounts WHERE deleted=0 ORDER BY pinned DESC, ord, name") fun observe(): Flow<List<AccountEntity>>
    @Query("SELECT * FROM accounts") suspend fun all(): List<AccountEntity>
    @Upsert suspend fun upsert(a: AccountEntity)
    @Query("SELECT id FROM accounts") suspend fun ids(): List<String>
    @Query("SELECT COUNT(*) FROM accounts WHERE deleted=0") suspend fun count(): Int
    @Query("SELECT * FROM accounts WHERE id=:id") suspend fun get(id: String): AccountEntity?
}

@Dao interface TxDao {
    @Query("SELECT * FROM transactions WHERE deleted=0 ORDER BY ts DESC, id DESC") fun observe(): Flow<List<TxEntity>>
    @Query("SELECT * FROM transactions WHERE id=:id") suspend fun get(id: String): TxEntity?
    @Query("SELECT * FROM transactions WHERE substr(ts,1,7)=:ym") suspend fun month(ym: String): List<TxEntity>
    @Query("SELECT DISTINCT substr(ts,1,7) FROM transactions WHERE deleted=0") suspend fun monthKeys(): List<String>
    @Query("SELECT id FROM transactions WHERE deleted=1") suspend fun deletedIds(): List<String>
    @Query("SELECT COUNT(*) FROM transactions WHERE deleted=0") suspend fun count(): Int
    @Upsert suspend fun upsert(t: TxEntity)
    @Query("SELECT id FROM transactions") suspend fun ids(): List<String>
    @Query("SELECT * FROM transactions WHERE deleted=1 ORDER BY updatedAt DESC LIMIT 200") fun observeDeleted(): Flow<List<TxEntity>>
    @Query("SELECT * FROM transactions WHERE deleted=0") suspend fun live(): List<TxEntity>
    @Query("SELECT * FROM transactions WHERE ref=:ref AND deleted=0") suspend fun byRef(ref: String): List<TxEntity>
}

@Dao interface DebtDao {
    @Query("SELECT * FROM debts WHERE deleted=0") fun observe(): Flow<List<DebtEntity>>
    @Query("SELECT * FROM debts") suspend fun all(): List<DebtEntity>
    @Upsert suspend fun upsert(d: DebtEntity)
    @Query("SELECT id FROM debts") suspend fun ids(): List<String>
}

@Dao interface TrustDao {
    @Query("SELECT * FROM trusts WHERE deleted=0") fun observe(): Flow<List<TrustEntity>>
    @Query("SELECT * FROM trusts") suspend fun all(): List<TrustEntity>
    @Upsert suspend fun upsert(t: TrustEntity)
    @Query("SELECT id FROM trusts") suspend fun ids(): List<String>
}

@Dao interface JamDao { @Query("SELECT * FROM jams WHERE deleted=0") fun observe(): Flow<List<JamEntity>>; @Query("SELECT * FROM jams") suspend fun all(): List<JamEntity>; @Upsert suspend fun upsert(e: JamEntity) }
@Dao interface GoalDao { @Query("SELECT * FROM goals WHERE deleted=0") fun observe(): Flow<List<GoalEntity>>; @Query("SELECT * FROM goals") suspend fun all(): List<GoalEntity>; @Upsert suspend fun upsert(e: GoalEntity) }
@Dao interface BillDao { @Query("SELECT * FROM bills WHERE deleted=0") fun observe(): Flow<List<BillEntity>>; @Query("SELECT * FROM bills") suspend fun all(): List<BillEntity>; @Upsert suspend fun upsert(e: BillEntity) }
@Dao interface InvDao { @Query("SELECT * FROM invs WHERE deleted=0") fun observe(): Flow<List<InvEntity>>; @Query("SELECT * FROM invs") suspend fun all(): List<InvEntity>; @Upsert suspend fun upsert(e: InvEntity) }

@Dao interface BudgetDao { @Query("SELECT * FROM budgets") fun observe(): Flow<List<BudgetEntity>>; @Query("SELECT * FROM budgets") suspend fun all(): List<BudgetEntity>
    @Query("DELETE FROM budgets") suspend fun clear(); @Upsert suspend fun upsert(e: BudgetEntity)
    @Query("DELETE FROM budgets WHERE cat=:c") suspend fun delete(c: String) }
@Dao interface RateDao { @Query("SELECT * FROM rates") fun observe(): Flow<List<RateEntity>>; @Query("SELECT * FROM rates") suspend fun all(): List<RateEntity>
    @Query("DELETE FROM rates") suspend fun clear(); @Upsert suspend fun upsert(e: RateEntity) }
@Dao interface TombDao { @Query("SELECT id FROM tombstones") suspend fun ids(): List<String>; @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(e: TombEntity) }

@Dao interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY kind, ord") fun observe(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM categories ORDER BY kind, ord") suspend fun all(): List<CategoryEntity>
    @Upsert suspend fun upsert(c: CategoryEntity)
    @Query("DELETE FROM categories") suspend fun clear()
    @Query("SELECT COUNT(*) FROM categories") suspend fun count(): Int
    @Query("SELECT name FROM categories WHERE kind=:k") suspend fun names(k: String): List<String>
    @Query("DELETE FROM categories WHERE kind=:k AND name=:n") suspend fun delete(k: String, n: String)
}

@Dao interface AuditDao {
    @Insert suspend fun insert(a: AuditEntity)
    @Query("SELECT * FROM audit_logs ORDER BY at DESC LIMIT :n") fun recent(n: Int): Flow<List<AuditEntity>>
}

@Dao interface SyncDao {
    /** REPLACE على docKey الفريد: آخر محتوى للمستند هو اللي يترفع، وseq الجديد = ختم جديد (التعديل أثناء الرفع ما بيتمسحش). */
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun enqueue(op: SyncOpEntity)
    @Query("SELECT * FROM sync_queue ORDER BY seq") suspend fun pending(): List<SyncOpEntity>
    @Query("SELECT COUNT(*) FROM sync_queue") fun pendingCount(): Flow<Int>
    @Query("DELETE FROM sync_queue WHERE docKey=:key AND seq=:seq") suspend fun complete(key: String, seq: Long)
    @Query("UPDATE sync_queue SET attempts=attempts+1 WHERE docKey=:key") suspend fun bump(key: String)
}

@Dao interface SyncBaseDao { @Query("SELECT * FROM sync_base WHERE id=1") suspend fun get(): SyncBaseEntity?; @Upsert suspend fun put(e: SyncBaseEntity) }

@Dao interface ConflictDao {
    @Query("SELECT * FROM conflicts WHERE resolved=0 ORDER BY at DESC") fun open(): Flow<List<ConflictEntity>>
    @Upsert suspend fun upsert(c: ConflictEntity)
    @Query("UPDATE conflicts SET resolved=1 WHERE cid=:cid") suspend fun resolve(cid: String)
}

@Dao interface SettingDao {
    @Query("SELECT value FROM settings WHERE `key`=:k") suspend fun get(k: String): String?
    @Upsert suspend fun put(s: SettingEntity)
    @Query("SELECT * FROM settings") fun observeAll(): Flow<List<SettingEntity>>
}
