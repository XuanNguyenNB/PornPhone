package com.xuannguyen.phonewarranty.backup

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * Reopens the app after a restore. Runs in its own process (":restart", see the manifest) so it outlives the main
 * process it kills; an activity started from the dying process itself dies with it and leaves the user on the home screen.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Process.killProcess(intent.getIntExtra(PID, 0))
        startActivity(packageManager.getLaunchIntentForPackage(packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        const val PID = "pid"
    }
}
