package `in`.saath.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import `in`.saath.voice.ui.MainActivity

/** Public launcher. Only the app's private widget/tile intents can request the microphone. */
class LauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        finish()
    }
}
