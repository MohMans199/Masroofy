package dev.masroofy.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import com.google.firebase.firestore.ListenerRegistration
import dev.masroofy.app.cloud.Cloud
import dev.masroofy.app.sync.SyncScheduler
import dev.masroofy.app.ui.AppRoot

class MainActivity : FragmentActivity() {
    private var listener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppRoot(this, application as MasroofyApp) }
    }

    /** والتطبيق مفتوح: نسمع تغييرات السحابة (من الموقع أو جهاز تاني) ونزامن فورًا. التطبيق مش بيحتاج نت للفتح؛ الاستماع بيتجاهل الفشل بصمت. */
    override fun onStart() { super.onStart(); restartListen(); SyncScheduler.kick(this, 0) }
    override fun onStop() { listener?.remove(); listener = null; super.onStop() }

    fun restartListen() {
        listener?.remove(); listener = null
        val app = application as MasroofyApp; val u = Cloud.user(this)
        if (app.isLinked && app.reg.syncEnabled && u != null && u.uid == app.owner) listener = Cloud.listen(this, u.uid) { SyncScheduler.kick(this, 0) }
    }
}
