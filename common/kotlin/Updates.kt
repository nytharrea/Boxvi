@file:Suppress("DEPRECATION")
package app.boxvi.android

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.*
import uniffi.boxvi.UpdateFlow
import uniffi.boxvi.UpdateAction

private fun Context.fetchUpdate(update:UpdateFlow):Uri {
    val folder=File(cacheDir,"updates").apply { mkdirs() }
    val apk=File.createTempFile("release-", ".apk",folder)
    try {
        check(update.download(apk.absolutePath))
        val pm=packageManager
        val candidate=checkNotNull(pm.getPackageArchiveInfo(apk.path,PackageManager.GET_SIGNATURES))
        val installed=pm.getPackageInfo(packageName,PackageManager.GET_SIGNATURES)
        check(update.verify(candidate.packageName,installed.versionCode,candidate.versionCode,
            candidate.versionName.orEmpty(),checkNotNull(installed.signatures).single().toByteArray(),
            checkNotNull(candidate.signatures).single().toByteArray()))
        return FileProvider.getUriForFile(this,"$packageName.updates",apk)
    } catch(e:Exception){apk.delete();throw e}
}

@Composable fun UpdateButton(){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val flow=remember{UpdateFlow()}
    var state by remember{mutableStateOf(flow.view())}
    DisposableEffect(flow){onDispose{flow.close()}}
    OutlinedButton(enabled=!state.busy,onClick={
        scope.launch {
            try {
                val action=flow.begin(ctx.packageManager.canRequestPackageInstalls())
                state=flow.view()
                when(action){
                    UpdateAction.CHECK->withContext(Dispatchers.IO){
                        flow.check(ctx.packageName,ctx.packageManager.getPackageInfo(ctx.packageName,0).versionCode)
                    }
                    UpdateAction.PERMISSION->ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+ctx.packageName)))
                    UpdateAction.DOWNLOAD->{
                        val uri=withContext(Dispatchers.IO){ctx.fetchUpdate(flow)}
                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        flow.installerOpened()
                    }
                    UpdateAction.IDLE->Unit
                }
            } catch(e:CancellationException){throw e}
            catch(e:Exception){if(isActive)flow.failed()}
            if(isActive)state=flow.view()
        }
    }){Text(state.button)}
    if(state.message.isNotEmpty())Text(state.message)
}
