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
import uniffi.boxvi.Update
import uniffi.boxvi.checkUpdate

private fun Context.fetchUpdate(update:Update):Uri {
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
    var pending by remember{mutableStateOf<Update?>(null)}
    var status by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    OutlinedButton(enabled=!busy,onClick={
        scope.launch {
            busy=true
            try {
                val update=pending
                if(update==null){
                    status="Checking for updates…"
                    val latest=withContext(Dispatchers.IO){
                        checkNotNull(checkUpdate(ctx.packageName))
                    }
                    if(latest.available(ctx.packageManager.getPackageInfo(ctx.packageName,0).versionCode)){
                        pending=latest
                        status="A new version is available."
                    }else {latest.close();status="Boxvi is up to date."}
                }else if(!ctx.packageManager.canRequestPackageInstalls()){
                    status="Allow installation, then return and tap Update again."
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+ctx.packageName)))
                }else{
                    status="Downloading and verifying…"
                    val uri=withContext(Dispatchers.IO){ctx.fetchUpdate(update)}
                    ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    status="Verified update. Follow the Android instructions."
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){status="Couldn’t check or install this update. Try GitHub Releases."}
            finally{busy=false}
        }
    }){Text(pending?.let{"Update to "+it.version()} ?: "Check for updates")}
    if(status.isNotEmpty())Text(status)
}
