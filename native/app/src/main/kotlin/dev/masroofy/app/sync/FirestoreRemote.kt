package dev.masroofy.app.sync

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import dev.masroofy.core.J
import dev.masroofy.core.Remote
import dev.masroofy.core.WebSync

/**
 * Firestore الحقيقي: users/{uid}/docs/{docId} (نفس مسارات الموقع). كل دوال الشبكة بتتنادى من خيط خلفي (عامل المزامنة) وبتتحجب بـTasks.await.
 * الـtransaction بيعيد المحاولة لوحده لو في تعارض (فالدالة اللي جواه ما بتعملش أي أثر جانبي غير read/set).
 */
class FirestoreRemote(uid: String) : Remote {
    private val db = FirebaseFirestore.getInstance()
    private val col = db.collection("users").document(uid).collection("docs")

    override fun <T> transaction(fn: (WebSync.TxOps) -> T): T = Tasks.await(db.runTransaction { t ->
        fn(object : WebSync.TxOps {
            @Suppress("UNCHECKED_CAST") override fun get(path: String): J? = t.get(col.document(path)).takeIf { it.exists() }?.data as? J
            override fun set(path: String, data: J) { t.set(col.document(path), data) }
            override fun delete(path: String) { t.delete(col.document(path)) }
        })
    })

    @Suppress("UNCHECKED_CAST") override fun docsChangedSince(t: Long): Map<String, J> =
        Tasks.await(col.whereGreaterThan("_t", t).get(Source.SERVER)).documents.associate { it.id to ((it.data ?: emptyMap<String, Any?>()) as J) }

    @Suppress("UNCHECKED_CAST") override fun read(path: String): J? = Tasks.await(col.document(path).get(Source.SERVER)).takeIf { it.exists() }?.data as? J
}
