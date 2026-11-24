package com.anandu.windsor.security

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.glance.appwidget.updateAll
import com.anandu.windsor.widget.CarWidget
import com.anandu.windsor.work.CarRepository
import com.anandu.windsor.work.Command
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * See-through screen the widget opens for a command: it shows only the system fingerprint/face
 * sheet, sends the command once the check passes, and closes. The command keeps running after the
 * screen closes (it takes 10–30 s), and the widget redraws when it finishes.
 */
class AuthActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val command = intent.getStringExtra(EXTRA_COMMAND)?.let { name -> Command.entries.firstOrNull { it.name == name } }
        if (command == null) {
            finish()
            return
        }
        Biometric.authenticate(
            this, "Confirm it's you", command.label,
            onFail = { reason ->
                if (reason != "Cancelled") Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
                finish()
            },
        ) {
            val app = applicationContext
            intent.getIntExtra(EXTRA_DISMISS, 0).takeIf { it != 0 }?.let { androidx.core.app.NotificationManagerCompat.from(app).cancel(it) }
            background.launch {
                runCatching { CarRepository.get(app).run(command) }
                    .onFailure { e -> launch(Dispatchers.Main) { Toast.makeText(app, "${command.label} failed: ${e.message}", Toast.LENGTH_LONG).show() } }
                runCatching { CarWidget().updateAll(app) }
            }
            Toast.makeText(this, "${command.label}: sending to car…", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    companion object {
        const val EXTRA_COMMAND = "command"
        /** Notification id to clear once the command is confirmed. */
        const val EXTRA_DISMISS = "dismiss"

        /** Outlives the activity so a command isn't cut off when the screen closes. */
        private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        fun intent(context: Context, command: Command) =
            Intent(context, AuthActivity::class.java).putExtra(EXTRA_COMMAND, command.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
    }
}
