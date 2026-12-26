package app.boxvi.android

import android.content.Context
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import uniffi.boxvi.Entry
import kotlinx.coroutines.*
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel

val colors @Composable get() = MaterialTheme.colorScheme
val muted @Composable get() = colors.onSurfaceVariant
val tile @Composable get() = colors.surface
val chip @Composable get() = colors.surfaceVariant
val accent @Composable get() = colors.primary
fun round(n:Int)=RoundedCornerShape(n.dp)

class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContent { Home() }
    }
}

@Composable fun Label(s:String, modifier:Modifier=Modifier, color:Color=muted, size:Int=12, bold:Boolean=false, lines:Int=2){
    Text(s,modifier,color=color,fontSize=size.sp,lineHeight=(size+5).sp,fontWeight=if(bold)FontWeight.Bold else FontWeight.Medium,maxLines=lines,overflow=TextOverflow.Ellipsis)
}

@Composable fun Glyph(res:Int,name:String?=null,size:Int=19,color:Color=colors.onSurface){
    Icon(painterResource(res),name,Modifier.size(size.dp),tint=color)
}
@Composable fun Action(res:Int,name:String,go:()->Unit){
    Box(Modifier.size(42.dp).clip(round(15)).background(chip).clickable(onClick=go),contentAlignment=Alignment.Center){ Glyph(res,name) }
}
@Composable fun Pick(label:String,on:Boolean,mod:Modifier=Modifier,go:()->Unit){
    Box(mod.heightIn(min=39.dp).clip(round(if(on)24 else 10)).background(if(on) colors.secondary else chip).clickable(onClick=go).padding(horizontal=9.dp,vertical=8.dp),contentAlignment=Alignment.Center){
        Label(label,color=if(on)colors.onSecondary else colors.onSurface,size=12,bold=true,lines=1)
    }
}
@Composable fun Choices(options:List<String>,choice:String,go:(String)->Unit){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        options.forEach {Pick(it,it==choice,Modifier.weight(1f)){go(it)}}
    }
}
@Composable fun Title(t:String){
    Label(t,Modifier.padding(top=8.dp,bottom=3.dp),colors.onSurface,21,true)
}
@Composable fun Info(icon:Int,title:String,desc:String,action:(()->Unit)?=null){
    Row(Modifier.fillMaxWidth().clip(round(19)).background(tile).then(if(action==null)Modifier else Modifier.clickable(onClick=action)).padding(14.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Box(Modifier.size(40.dp).clip(round(14)).background(accent.copy(alpha=.12f)),contentAlignment=Alignment.Center){Glyph(icon,color=accent)}
        Column(Modifier.weight(1f)){
            Label(title,color=colors.onSurface,size=14,bold=true)
            if(desc.isNotBlank())Label(desc,lines=4)
        }
        if(action!=null)Label("›",size=20)
    }
}
@Composable fun Brand(cloud:Boolean,size:Int=35){
    Image(painterResource(if(cloud)R.drawable.cloud else R.drawable.boxvi),"Boxvi",Modifier.size(size.dp).background(Color(0xff030e31),CircleShape))
}
class Prefs(val ctx:Context){
    private val store=ctx.getSharedPreferences("display",Context.MODE_PRIVATE)
    var theme by mutableStateOf(store.getString("theme","Midnight")!!)
    var grid by mutableStateOf(store.getBoolean("grid",true))
    var cinema by mutableStateOf(store.getBoolean("cinema",true))
    var auto by mutableStateOf(store.getBoolean("auto",false))
    var cloud by mutableStateOf(ctx.packageManager.getComponentEnabledSetting(ctx.alias(true))==PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    fun persist(){store.edit().putString("theme",theme).putBoolean("grid",grid).putBoolean("cinema",cinema).putBoolean("auto",auto).apply()}
}

@OptIn(ExperimentalMaterial3Api::class,ExperimentalMaterial3ExpressiveApi::class)
@Composable fun Home(m:LibraryModel=viewModel()){
    val ctx=LocalContext.current
    val prefs=remember{Prefs(ctx.applicationContext)}
    val light=prefs.theme=="Light"
    val scheme=if(light) lightColorScheme(background=Color(0xfff2f5fb),surface=Color.White,surfaceVariant=Color(0xffe4ebf5),
        secondary=Color(0xff223b54),onSecondary=Color.White,primary=Color(0xff006f73),onSurfaceVariant=Color(0xff526478))
    else darkColorScheme(primary=Color(0xff40d7cc),onPrimary=Color(0xff002521),
        background=if(prefs.theme=="AMOLED") Color.Black else Color(0xff0b0e15),surface=Color(0xff141922),
        surfaceVariant=Color(0xff202632),onSurface=Color(0xfff4f7fc),onBackground=Color(0xfff4f7fc),onSurfaceVariant=Color(0xff9fb1c9),
        secondary=Color(0xffd8e1ee),onSecondary=Color(0xff101622))
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){uri->
        val selected=m.pending;m.pending=null
        if(uri!=null&&selected!=null)m.save(uri,selected)
    }
    val save:(Media)->Unit={file->
        if(!m.busy && m.saving==null) {
            m.pending=file
            try { picker.launch(uniffi.boxvi.suggestedName(file.name)) }
            catch(e:Exception){m.pending=null;m.message="No file picker is available on this device."}
        } else m.message="Wait for the current transfer to finish."
    }
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(m.connected,prefs.auto,lifecycle){
        if(m.connected&&prefs.auto)while(true){
            delay(m.refreshInterval)
            m.tick(lifecycle.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        }
    }
    val tv=LocalConfiguration.current.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION || ctx.packageName.endsWith(".tv")
    MaterialExpressiveTheme(colorScheme=scheme,motionScheme=MotionScheme.expressive()){
        val playing=m.playing
        if(playing!=null){Player(m,playing);return@MaterialExpressiveTheme}
        BackHandler(m.connected&&(m.tab!=0||m.searching||m.section!="")){
            when{m.searching->m.closeSearch();m.section!=""->m.section="";else->m.navigate(0)}
        }
        Surface(Modifier.fillMaxSize(),color=colors.background){
            Column(Modifier.safeDrawingPadding().fillMaxSize().onPreviewKeyEvent { event ->
                val key=event.nativeKeyEvent
                if(tv && m.canRefresh && key.keyCode==android.view.KeyEvent.KEYCODE_MENU){
                    if(key.action==android.view.KeyEvent.ACTION_DOWN && key.repeatCount==0)m.refreshCurrent()
                    true
                }else false
            }){
                if(m.connected && m.searching){
                    val focus=remember{FocusRequester()}
                    OutlinedTextField(m.query,{m.query=it},Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=5.dp).focusRequester(focus),
                        placeholder={Text(if(m.tab==2)"Search settings" else "Search loaded files")},singleLine=true,shape=round(28),
                        leadingIcon={Glyph(R.drawable.ic_search)},trailingIcon={IconButton({m.closeSearch()}){Glyph(R.drawable.ic_close,"Close search")}})
                    LaunchedEffect(focus){focus.requestFocus()}
                }else
                Row(Modifier.fillMaxWidth().background(tile.copy(alpha=.75f)).padding(horizontal=14.dp,vertical=9.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    Row(Modifier.weight(1f).clip(round(20)).clickable{if(m.connected)m.panel("Account")else m.panel("Appearance")},verticalAlignment=Alignment.CenterVertically){
                        Brand(prefs.cloud)
                        Label("Boxvi",Modifier.padding(start=7.dp),colors.onSurface,16,true)
                    }
                    if(m.connected){
                        BadgedBox(badge={if(m.basket.isNotEmpty())Badge{Text(m.basket.size.toString())}}){
                            Action(R.drawable.ic_basket,"Basket"){m.panel("Basket")}
                        }
                        if(m.tab!=1)Action(R.drawable.ic_search,if(m.tab==2)"Search settings" else "Search files"){m.searching=true}
                        Action(R.drawable.ic_bell,"Notifications"){m.panel("Notifications")}
                    } else Action(R.drawable.ic_tiles,"Appearance"){m.panel("Appearance")}
                }
                if(m.busy && (!m.refreshing || tv || !m.canRefresh)) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(m.message!=""&&m.sheet=="") Notice(m)
                Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.TopCenter){
                    if(!m.connected) Login(m,prefs)
                    else {
                        val content: @Composable ()->Unit = {
                            when(m.tab){
                                0->LibraryScreen(m,prefs)
                                1->ActivityScreen(m)
                                2->Settings(m,prefs)
                            }
                        }
                        if(tv || (m.tab==1 && m.activityTab=="Device")) content()
                        else {
                            val pull=rememberPullToRefreshState()
                            PullToRefreshBox(isRefreshing=m.refreshing,onRefresh=m::refreshCurrent,
                                state=pull,modifier=Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter,
                                indicator={PullToRefreshDefaults.LoadingIndicator(pull,m.refreshing,Modifier.align(Alignment.TopCenter))}
                            ){content()}
                        }
                    }
                    if(m.connected&&m.tab==0) FloatingActionButton({m.sheet="Add to TorBox"},Modifier.align(Alignment.BottomEnd).padding(18.dp),containerColor=Color(0xff36c5c8),contentColor=Color(0xff042731),shape=round(23)){
                        Glyph(R.drawable.ic_add,"Add to TorBox",27,Color(0xff042731))
                    }
                }
                if(m.connected) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp).clip(round(30)).background(tile).padding(5.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf("Library","Activity","Settings").forEachIndexed {i,t->
                        val fg=if(m.tab==i)colors.onSecondary else colors.onSurface
                        Row(Modifier.weight(1f).heightIn(min=46.dp).clip(round(if(i==1)10 else 24)).background(if(m.tab==i)colors.secondary else chip)
                            .clickable{m.navigate(i)}.padding(horizontal=3.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                            Glyph(listOf(R.drawable.ic_stack,R.drawable.ic_pulse,R.drawable.ic_tiles)[i],size=16,color=fg)
                            Label(t,Modifier.padding(start=5.dp),fg,12,true,1)
                            if(i==1 && (m.saving!=null||m.screen.downloading>0)) Box(Modifier.padding(start=4.dp).size(5.dp).background(Color(0xff16bcf3),CircleShape))
                        }
                    }
                }
            }
        }
        if(m.sheet.isNotEmpty()){
            ModalBottomSheet(onDismissRequest={m.sheet=""},sheetState=rememberBottomSheetState(SheetValue.Hidden,setOf(SheetValue.Hidden,SheetValue.Expanded)),containerColor=tile){
                SheetContent(m,prefs,save)
            }
        }
    }
}
@Composable fun Notice(m:LibraryModel){
    Row(Modifier.fillMaxWidth().background(accent.copy(alpha=.1f)).clickable{m.message=""}.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
        Label(m.message,Modifier.weight(1f),colors.onSurface,13,lines=4)
        Glyph(R.drawable.ic_close,"Dismiss",16)
    }
}
@Composable fun Login(m:LibraryModel,p:Prefs){
    val key=remember {TextFieldState()}
    val saved=m.screen.remembered
    var persist by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max=530.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.Center){
        Brand(p.cloud,80)
        Spacer(Modifier.height(22.dp))
        Label("Your TorBox library",color=colors.onSurface,size=29,bold=true)
        Label("Find your files, follow downloads and pick up where you left off.",Modifier.padding(vertical=14.dp),size=15,lines=4)
        if(saved){
            Button({m.connect(null,true)},enabled=!m.busy){Text("Use saved account")}
            TextButton({m.disconnect()},enabled=!m.busy){Text("Forget saved account")}
        }else{
            OutlinedSecureTextField(key,Modifier.fillMaxWidth(),label={Text("TorBox API key")},shape=round(19),textObfuscationMode=TextObfuscationMode.Hidden)
            ToggleRow("Remember me","Save my TorBox and poster keys on this device.",persist){persist=it}
            Button({m.connect(key.text.toString(),persist)},Modifier.fillMaxWidth().padding(vertical=16.dp).height(54.dp),enabled=key.text.isNotBlank()&&!m.busy){
                Text(if(m.busy)"Connecting…" else "Connect to TorBox")
            }
        }
    }
}

fun Context.alias(cloud: Boolean) =
    ComponentName(packageName, "app.boxvi.android." + if (cloud) "Cloud" else "Classic")

fun Context.changeIcon(cloud: Boolean) {
    val pm = packageManager
    val on = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    val off = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    val flags = PackageManager.DONT_KILL_APP
    pm.setComponentEnabledSetting(alias(cloud), on, flags)
    try {
        pm.setComponentEnabledSetting(alias(!cloud), off, flags)
    } catch (e: Exception) {
        pm.setComponentEnabledSetting(alias(cloud), off, flags)
        throw e
    }
}

