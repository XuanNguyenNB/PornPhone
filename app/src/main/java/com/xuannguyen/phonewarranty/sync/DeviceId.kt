package com.xuannguyen.phonewarranty.sync

import android.content.Context
import java.security.SecureRandom

/** Random id of this install; a reinstall counts as a new phone. Names this phone's change files on Drive. */
fun deviceId(context: Context): String {
    val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    prefs.getString("device", null)?.let { return it }
    val id = ByteArray(5).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    prefs.edit().putString("device", id).commit()
    return id
}
