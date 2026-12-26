package app.boxvi.android

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import uniffi.boxvi.BoxviApp
import uniffi.boxvi.Entry


typealias Media = uniffi.boxvi.Media
typealias Playback = uniffi.boxvi.Playback

// The ViewModel retains a Rust runtime through rotations. Only presentation state lives here.
class LibraryModel(app:Application): AndroidViewModel(app) {
    private val core = BoxviApp(Vault(app))
    @OptIn(ExperimentalCoroutinesApi::class)
    private val images = Dispatchers.IO.limitedParallelism(3)
    var screen by mutableStateOf(core.snapshot())
        private set
    var revision by mutableLongStateOf(0)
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
    var busy by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
    var details by mutableStateOf<Entry?>(null)
    var tab by mutableIntStateOf(0)
    var settingsTab by mutableStateOf("TorBox")
    var section by mutableStateOf("")
    var sheet by mutableStateOf("")
    var category by mutableStateOf("All")
    var sort by mutableStateOf("Recent")
    var active by mutableStateOf("All")
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    var activityTab by mutableStateOf("Transfers")
    var pending by mutableStateOf<Media?>(null)
    var written by mutableLongStateOf(0L)
        private set

    private fun render() { screen=core.snapshot() }
    private fun submit(
        done:()->Unit={},
        pull:Boolean=false,
        action: BoxviApp.()->String
    ) {
        if(busy)return
        busy=true
        refreshing=pull
        message=""
        viewModelScope.launch {
            try {
                message=withContext(Dispatchers.IO){core.action()}
                render()
                revision++
                if(message.isEmpty() || !connected)done()
            } catch(e:CancellationException){throw e}
            catch(e:Exception){message="Something went wrong. Please try again."}
            finally{refreshing=false;busy=false}
        }
    }
    fun closeSearch(){query="";searching=false}
    fun navigate(index:Int){
        closeSearch()
        section=""
        tab=index
        if(index==2 && account==null)accountInfo()
    }
    val canRefresh get()=connected && sheet.isEmpty() && !(tab==1 && activityTab=="Device")
    fun refreshCurrent(){
        if(!canRefresh || busy)return
        val page=tab
        val feed=activityTab
        submit(pull=true){refreshView(page,feed)}
    }
    fun connect(key:String?,remember:Boolean) = submit { this.connect(key,remember) }
    fun disconnect() = submit({
        tab=0; settingsTab="TorBox"; section=""; sheet=""; details=null; pending=null
        query=""; searching=false; active="All"; category="All"; sort="Recent"
        activityTab="Transfers"; written=0
    }) { this.disconnect() }
    fun saveArt(value:String) = submit({sheet=""}) { setArt(value) }
    fun load(append:Boolean=false) = submit { refresh(append) }
    fun accountInfo() = submit { fetch("account") }
    fun edit(key:String,input:String,checked:Boolean,chosen:List<String>) =
        submit({sheet="";message="Settings saved."}) { this.edit(key,input,checked,chosen) }

    fun panel(name:String){
        sheet=name
        when(name){
            "Notifications" -> submit { fetch("news") }
            "Account","TorBox" -> accountInfo()
        }
    }
    fun switchFeed(name:String){
        activityTab=name
        if(name=="Cloud" || name=="RSS") submit { refreshView(1,name) }
    }
    fun open(entry:Entry){
        if(busy)return
        details=entry
        sheet="Files"
        submit { this.open(entry) }
    }
    fun add(source:String,link:String){
        var notice=""
        submit({
            sheet=""; navigate(1); activityTab="Transfers"; active="All"; message=notice
        }){
            val result=this.add(source,link)
            notice=result.message
            if(result.ok)"" else notice
        }
    }
    fun control(entry:Entry) = submit({sheet=""}) { this.control(entry) }
    fun play(media:Media) = submit({sheet=""}) { this.play(media) }
    fun closePlayer(){core.closePlayer();render()}
    fun progress(media:Media,at:Int,total:Int){core.progress(media,at,total);render()}
    fun toggle(media:Media){core.toggle(media);render()}
    fun clearHistory(){core.clearHistory();render()}
    suspend fun rows(q:String,group:String,order:String)=withContext(Dispatchers.Default){core.rows(q,group,order)}
    suspend fun transfers(filter:String)=withContext(Dispatchers.Default){core.transfers(filter)}
    suspend fun artwork(entry:Entry)=withContext(images){core.artwork(entry)}
    val refreshInterval get()=core.refreshInterval()
    fun tick(foreground:Boolean){
        if(core.shouldRefresh(foreground,tab,activityTab,sheet.isNotEmpty()))load()
    }
    fun cancelSave()=core.cancelSave()
    fun save(uri:Uri,media:Media){
        if(!core.beginSave(media))return
        render()
        written=0
        sheet=""; navigate(1); activityTab="Device"
        viewModelScope.launch{
            val progress=launch{
                while(isActive){delay(250);written=core.written()}
            }
            try{
                withContext(Dispatchers.IO) {
                    AndroidDestination(getApplication<Application>().contentResolver,uri).use{ core.save(it) }
                }
            }finally{
                progress.cancel()
                if(isActive){written=core.written();render()}
            }
        }
    }
    override fun onCleared(){
        core.cancelSave()
        core.close()
        super.onCleared()
    }
}
