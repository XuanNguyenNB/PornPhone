package com.xuannguyen.phonewarranty.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.backup.DriveAuth
import kotlinx.coroutines.launch

/** Human words for auth/Drive failures; code 10 is the usual "OAuth client not set up for this app/SHA-1". */
fun authError(e: Exception): String = when {
    e is ApiException && e.statusCode == CommonStatusCodes.DEVELOPER_ERROR -> "App chưa được cấu hình Google Cloud (xem docs/google-drive-setup.md)"
    e is ApiException && e.statusCode == CommonStatusCodes.NETWORK_ERROR -> "Không có mạng"
    else -> e.message ?: "Lỗi không xác định"
}

/** Runs blocks with a Drive token, showing Google's consent screen first when needed. [busy] is the running block's label. */
class DriveAccess {
    var busy by mutableStateOf<String?>(null)
    internal var start: (String, suspend (String) -> Unit) -> Unit = { _, _ -> }
    fun run(label: String, block: suspend (String) -> Unit) = start(label, block)
}

@Composable
fun rememberDriveAccess(say: (String) -> Unit): DriveAccess {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    val access = remember { DriveAccess() }
    var pending by remember { mutableStateOf<(suspend (String) -> Unit)?>(null) }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val block = pending.also { pending = null } ?: return@rememberLauncherForActivityResult
        if (res.resultCode != Activity.RESULT_OK) { access.busy = null; say("Đã hủy kết nối Google"); return@rememberLauncherForActivityResult }
        val token = runCatching { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(res.data).accessToken }.getOrNull()
        if (token == null) { access.busy = null; say("Không lấy được quyền Google Drive"); return@rememberLauncherForActivityResult }
        scope.launch { try { block(token) } catch (e: Exception) { say(authError(e)) } finally { access.busy = null } }
    }

    access.start = { label, block ->
        if (app.decoy) say("Không kết nối được Google Drive. Thử lại sau.")
        else {
            access.busy = label
            scope.launch {
                try {
                    val r = DriveAuth.authorize(context)
                    val intent = r.pendingIntent
                    if (r.hasResolution() && intent != null) { pending = block; consent.launch(IntentSenderRequest.Builder(intent.intentSender).build()); return@launch }
                    block(r.accessToken!!)
                    access.busy = null
                } catch (e: Exception) {
                    access.busy = null
                    say(authError(e))
                }
            }
        }
    }
    return access
}
