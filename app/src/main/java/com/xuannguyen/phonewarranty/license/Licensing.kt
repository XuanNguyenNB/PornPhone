package com.xuannguyen.phonewarranty.license

import android.content.Context
import androidx.core.content.edit
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.backup.BackupManager
import com.xuannguyen.phonewarranty.logic.today
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

/** The pasted Pro code (kept on this phone; each phone of a shop pastes the same one) and the plan it gives. */
object Licensing {
    private val code = MutableStateFlow<String?>(null)

    private fun prefs(context: Context) = context.getSharedPreferences("license", Context.MODE_PRIVATE)

    fun load(context: Context) { code.value = prefs(context).getString("code", null) }

    fun license(): License? = code.value?.let(::parseLicense)

    /** Stores [newCode] after [activationError] said it is good for this phone. */
    fun save(context: Context, newCode: String) {
        val clean = newCode.filterNot(Char::isWhitespace)
        prefs(context).edit { putString("code", clean) }
        code.value = clean
    }

    /** For screens: follows the Drive account, the phones on record and the pasted code. */
    fun observe(app: App): Flow<Plan> =
        combine(BackupManager.state(app), app.db.devices().observeOldestCreatedAt(), code) { backup, oldest, c ->
            planFor(c?.let(::parseLicense), backup.email, oldest, today())
        }

    /** For background work (sync), which runs on the real database without the UI unlocked. */
    suspend fun current(app: App): Plan =
        planFor(license(), BackupManager.state(app).first().email, app.realDb().devices().oldestCreatedAt(), today())
}
