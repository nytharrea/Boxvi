package app.boxvi.android
import uniffi.boxvi.UiEvent

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import uniffi.boxvi.BoxviApp
import uniffi.boxvi.Entry
import uniffi.boxvi.PlayerEvent

typealias Media = uniffi.boxvi.Media
typealias Playback = uniffi.boxvi.Playback
typealias Prefs = uniffi.boxvi.Display

// Keep the native session through rotations. Android supplies storage, the main
// thread and the I/O dispatcher. Rust decides which events require background work.
class LibraryModel(app:Application): AndroidViewModel(app) {
    private val store = app.getSharedPreferences("display",Context.MODE_PRIVATE)
    private val core = BoxviApp(Vault(app)).apply {
        restoreDisplay(store.all.mapValues { it.value.toString() },
            app.packageManager.getComponentEnabledSetting(app.alias(true)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val images = Dispatchers.IO.limitedParallelism(3)
    var screen by mutableStateOf(core.snapshot())
        private set
    var view by mutableStateOf(core.view())
        private set
    var written by mutableLongStateOf(0L)
        private set
    val connected get() = screen.connected
    val saving get() = screen.saving
    val playing get() = screen.playing
    val watched get() = screen.watched
    val basket get() = screen.basket
    val account get() = screen.account
    val more get() = screen.more
    val news get() = screen.news
    val files get() = screen.files
    val busy get() = view.busy
    val refreshing get() = view.refreshing
    val message get() = view.message
    val details get() = view.details
    val tab get() = view.tab
    val settingsTab get() = view.settingsTab
    val section get() = view.section
    val sheet get() = view.sheet
    val category get() = view.category
    val sort get() = view.sort
    val active get() = view.active
    val query get() = view.query
    val searching get() = view.searching
    val activityTab get() = view.activityTab
    val revision get() = view.revision
    val canRefresh get() = view.canRefresh

    private fun render() {
        val next=core.view()
        val p=next.display
        if(p!=view.display)store.edit().putString("theme",p.theme).putBoolean("grid",p.grid)
            .putBoolean("cinema",p.cinema).putBoolean("auto",p.auto).apply()
        view=next
        screen=core.snapshot()
        written=core.written()
    }
    fun send(event:UiEvent){
        val scheduled=core.dispatch(event)
        render()
        if(scheduled)viewModelScope.launch {
            try { withContext(Dispatchers.IO){core.execute()} }
            catch(e:CancellationException){throw e}
            catch(e:Exception){core.executionFailed()}
            render()
        }
    }
    fun panel(name:String)=send(UiEvent.Panel(name))
    fun refreshCurrent()=send(UiEvent.Refresh)
    fun player(uid:String,event:PlayerEvent,position:Int,duration:Int){
        core.playerEvent(uid,event,position,duration)
        render()
    }
    suspend fun rows(q:String,group:String,order:String)=withContext(Dispatchers.Default){core.rows(q,group,order)}
    suspend fun transfers(filter:String)=withContext(Dispatchers.Default){core.transfers(filter)}
    suspend fun artwork(entry:Entry)=withContext(images){core.artwork(entry)}

    fun cancelSave()=core.cancelSave()
    fun pick(media:Media)=core.prepareSave(media).also{render()}
    fun destination(uri:Uri?){
        val accepted=core.destinationChosen(uri!=null)
        render()
        if(!accepted || uri==null)return
        viewModelScope.launch{
            val interval=core.progressInterval()
            val progress=launch{
                while(isActive){delay(interval);written=core.written()}
            }
            try{
                withContext(Dispatchers.IO) {
                    AndroidDestination(getApplication<Application>().contentResolver,uri).use{ core.save(it) }
                }
            }finally{
                progress.cancel()
                if(isActive)render()
            }
        }
    }
    override fun onCleared(){
        core.cancelSave()
        core.close()
        super.onCleared()
    }
}
