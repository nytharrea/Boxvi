package app.boxvi.android
import uniffi.boxvi.UiEvent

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
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.*
import android.os.Bundle
import android.view.WindowManager
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel

val colors @Composable get() = MaterialTheme.colorScheme
val muted @Composable get() = colors.onSurfaceVariant
val tile @Composable get() = if(colors.surface==Color.Black) colors.surfaceContainerLow else colors.surface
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
// Keep credential entry protected, including modal windows with a separate Android window.
internal fun protectCredentials(connected:Boolean,sheet:String):Boolean =
    !connected || sheet=="Player & media" || sheet=="Add to TorBox" ||
        (sheet.startsWith("field/") && fields.any{it.secret && sheet=="field/${it.key}"})

internal fun boxviColors(theme:String):ColorScheme {
    if(theme=="Light") return lightColorScheme(background=Color(0xfff2f5fb),surface=Color.White,surfaceVariant=Color(0xffe4ebf5),
        secondary=Color(0xff223b54),onSecondary=Color.White,primary=Color(0xff006f73),onSurfaceVariant=Color(0xff526478))
    val midnight=darkColorScheme(primary=Color(0xff40d7cc),onPrimary=Color(0xff002521),
        background=Color(0xff0b0e15),surface=Color(0xff141922),
        surfaceVariant=Color(0xff202632),onSurface=Color(0xfff4f7fc),onBackground=Color(0xfff4f7fc),onSurfaceVariant=Color(0xff9fb1c9),
        secondary=Color(0xffd8e1ee),onSecondary=Color(0xff101622))
    if(theme!="AMOLED") return midnight
    return midnight.copy(
        background=Color.Black, surface=Color.Black, surfaceDim=Color.Black,
        surfaceTint=Color.Transparent, surfaceBright=Color(0xff262626),
        surfaceContainerLowest=Color.Black, surfaceContainerLow=Color(0xff0e0e0e),
        surfaceContainer=Color(0xff141414), surfaceContainerHigh=Color(0xff1b1b1b),
        surfaceContainerHighest=Color(0xff242424), surfaceVariant=Color(0xff1c1c1c),
        onBackground=Color.White, onSurface=Color.White, onSurfaceVariant=Color(0xffbcbcbc),
        outline=Color(0xff858585), outlineVariant=Color(0xff3c3c3c)
    )
}

@Composable internal fun panelBrush(start:Color,end:Color):Brush {
    val stops=if(colors.surface==Color.Black) listOf(colors.surfaceContainer,colors.surfaceContainerLow)
        else listOf(start,end)
    return Brush.horizontalGradient(stops)
}

@OptIn(ExperimentalMaterial3Api::class,ExperimentalMaterial3ExpressiveApi::class)
@Composable fun Home(m:LibraryModel=viewModel()){
    val ctx=LocalContext.current
    val prefs=m.view.display
    val scheme=remember(prefs.theme){boxviColors(prefs.theme)}
    val protected=protectCredentials(m.connected,m.sheet)
    val window=androidx.activity.compose.LocalActivity.current?.window
    LaunchedEffect(window,protected){
        if(protected) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"),m::destination)
    val save:(Media)->Unit={file->
        m.pick(file)?.let { name->
            try { picker.launch(name) }
            catch(e:Exception){m.send(UiEvent.PickerFailed)}
        }
    }
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current
    val interval=m.view.refreshDelayMs
    LaunchedEffect(interval,lifecycle){
        if(interval!=null)lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
            while(isActive){delay(interval);m.send(UiEvent.Timer)}
        }
    }
    val tv=LocalConfiguration.current.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION || ctx.packageName.endsWith(".tv")
    MaterialExpressiveTheme(colorScheme=scheme,motionScheme=MotionScheme.expressive()){
        val playing=m.playing
        if(playing!=null){Player(m,playing);return@MaterialExpressiveTheme}
        BackHandler(m.view.canGoBack){m.send(UiEvent.Back)}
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
                    OutlinedTextField(m.query,{m.send(UiEvent.Query(it))},Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=5.dp).focusRequester(focus),
                        placeholder={Text(if(m.tab==2)"Search settings" else "Search loaded files")},singleLine=true,shape=round(28),
                        leadingIcon={Glyph(R.drawable.ic_search)},trailingIcon={IconButton({m.send(UiEvent.Search(false))}){Glyph(R.drawable.ic_close,"Close search")}})
                    LaunchedEffect(focus){focus.requestFocus()}
                }else if(m.connected){
                    Row(Modifier.fillMaxWidth().background(colors.surface.copy(alpha=.75f)).padding(horizontal=14.dp,vertical=9.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        Row(Modifier.weight(1f).clip(round(20)).clickable{m.send(UiEvent.Brand)},verticalAlignment=Alignment.CenterVertically){
                            Brand(prefs.cloud)
                            Label("Boxvi",Modifier.padding(start=7.dp),colors.onSurface,16,true)
                        }
                        BadgedBox(badge={if(m.basket.isNotEmpty())Badge{Text(m.basket.size.toString())}}){
                            Action(R.drawable.ic_basket,"Basket"){m.panel("Basket")}
                        }
                        if(m.tab!=1)Action(R.drawable.ic_search,if(m.tab==2)"Search settings" else "Search files"){m.send(UiEvent.Search(true))}
                        Action(R.drawable.ic_bell,"Notifications"){m.panel("Notifications")}
                    }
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
                        if(tv || !m.canRefresh) content()
                        else {
                            val pull=rememberPullToRefreshState()
                            PullToRefreshBox(isRefreshing=m.refreshing,onRefresh=m::refreshCurrent,
                                state=pull,modifier=Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter,
                                indicator={PullToRefreshDefaults.LoadingIndicator(pull,m.refreshing,Modifier.align(Alignment.TopCenter))}
                            ){content()}
                        }
                    }
                    if(m.connected&&m.tab==0) FloatingActionButton({m.panel("Add to TorBox")},Modifier.align(Alignment.BottomEnd).padding(18.dp),containerColor=Color(0xff36c5c8),contentColor=Color(0xff042731),shape=round(23)){
                        Glyph(R.drawable.ic_add,"Add to TorBox",27,Color(0xff042731))
                    }
                }
                if(m.connected) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp).clip(round(30)).background(colors.surface).padding(5.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    listOf("Library","Activity","Settings").forEachIndexed {i,t->
                        val fg=if(m.tab==i)colors.onSecondary else colors.onSurface
                        Row(Modifier.weight(1f).heightIn(min=46.dp).clip(round(if(i==1)10 else 24)).background(if(m.tab==i)colors.secondary else chip)
                            .clickable{m.send(UiEvent.Navigate(i))}.padding(horizontal=3.dp),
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
            ModalBottomSheet(onDismissRequest={m.panel("")},sheetState=rememberBottomSheetState(SheetValue.Hidden,setOf(SheetValue.Hidden,SheetValue.Expanded)),containerColor=colors.surface,
                properties=ModalBottomSheetProperties(securePolicy=if(protected) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)){
                SheetContent(m,prefs,save)
            }
        }
    }
}
@Composable fun Notice(m:LibraryModel){
    Row(Modifier.fillMaxWidth().background(accent.copy(alpha=.1f)).clickable{m.send(UiEvent.Notice(""))}.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
        Label(m.message,Modifier.weight(1f),colors.onSurface,13,lines=4)
        Glyph(R.drawable.ic_close,"Dismiss",16)
    }
}
@Composable fun Login(m:LibraryModel,p:Prefs){
    val key=remember {TextFieldState()}
    val saved=m.screen.remembered
    var persist by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max=530.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.Center){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Brand(p.cloud,64)
            Label("Boxvi",color=colors.onSurface,size=27,bold=true)
        }
        Spacer(Modifier.height(22.dp))
        Label("Your TorBox library",color=colors.onSurface,size=29,bold=true)
        Label("Find your files, follow downloads and pick up where you left off.",Modifier.padding(vertical=14.dp),size=15,lines=4)
        if(saved){
            Button({m.send(UiEvent.Connect(null,true))},enabled=!m.busy){Text("Use saved account")}
            TextButton({m.send(UiEvent.Disconnect)},enabled=!m.busy){Text("Forget saved account")}
        }else{
            OutlinedSecureTextField(key,Modifier.fillMaxWidth(),label={Text("TorBox API key")},shape=round(19),textObfuscationMode=TextObfuscationMode.Hidden)
            ToggleRow("Remember me","Save my TorBox and poster keys on this device.",persist){persist=it}
            Button({m.send(UiEvent.Connect(key.text.toString(),persist))},Modifier.fillMaxWidth().padding(vertical=16.dp).height(54.dp),enabled=key.text.isNotBlank()&&!m.busy){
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

