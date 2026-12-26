package app.boxvi.android
import uniffi.boxvi.UiEvent
import uniffi.boxvi.PlayerEvent

import uniffi.boxvi.amount

import android.content.Context
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import uniffi.boxvi.Entry
import kotlinx.coroutines.*
import android.net.Uri
import android.widget.VideoView
import android.widget.MediaController
import androidx.activity.compose.BackHandler
import androidx.compose.ui.viewinterop.AndroidView

@Composable fun Player(m:LibraryModel,play:Playback){
    val ctx=LocalContext.current
    val video=remember(play.media.uid){VideoView(ctx)}
    val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
    fun report(event:PlayerEvent){
        m.player(play.media.uid,event,video.currentPosition,video.duration)
    }
    DisposableEffect(video){
        val obs=androidx.lifecycle.LifecycleEventObserver{_,ev->
            if(ev==androidx.lifecycle.Lifecycle.Event.ON_PAUSE){report(PlayerEvent.PAUSED);video.pause()}
        }
        owner.lifecycle.addObserver(obs)
        onDispose{report(PlayerEvent.PAUSED);owner.lifecycle.removeObserver(obs);video.stopPlayback()}
    }
    BackHandler{report(PlayerEvent.CLOSED)}
    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()){
        AndroidView(factory={
            video.apply{
                setMediaController(MediaController(ctx).also{it.setAnchorView(this)})
                setOnErrorListener{_,_,_->report(PlayerEvent.ERROR);true}
                setOnCompletionListener{report(PlayerEvent.COMPLETED)}
                setOnPreparedListener{
                    uniffi.boxvi.playbackStart(play.resumeAt,duration)?.let{seekTo(it)}
                    start()
                }
                setVideoURI(Uri.parse(play.url))
            }
        },modifier=Modifier.fillMaxSize())
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically){
            Action(R.drawable.ic_back,"Close player"){report(PlayerEvent.CLOSED)}
            Label(play.media.name,Modifier.padding(10.dp),Color.White,13,true)
        }
    }
}
@Composable fun SheetContent(m:LibraryModel,p:Prefs,save:(Media)->Unit){
    val field=fields.find{m.sheet=="field/${it.key}"}
    val ctx=LocalContext.current
    val shot=m.sheet
    val paragraphs=remember(shot){
        val document=when(shot){
            "License"->R.raw.gpl
            "Privacy Policy"->R.raw.privacy
            else->null
        }
        if(document!=null)ctx.resources.openRawResource(document).bufferedReader().use{it.readText()}.split("\n\n")
        else emptyList()
    }
    val e=m.details
    val basket=m.sheet=="Basket"
    val list=remember(m.files,m.basket,shot,m.busy){
        uniffi.boxvi.fileChoices(m.files,m.basket,shot,m.busy)
    }
    val posterKey=remember(shot){TextFieldState()}
    var input by remember(shot){mutableStateOf("")}
    LazyColumn(Modifier.fillMaxWidth().imePadding(),contentPadding=PaddingValues(16.dp,0.dp,16.dp,34.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Row(verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.weight(1f)){Title(field?.label?:shot)}
            Action(R.drawable.ic_close,"Close"){m.panel("")}
        }}
        if(m.busy)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
        if(m.message.isNotBlank())item{Notice(m)}
        when(shot){
            "Files","Basket"->{
                if(!basket&&e!=null){
                    item{
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
                            Cover(m,e,Modifier.size(83.dp,110.dp).clip(round(17)),true)
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                Label(e.title,color=colors.onSurface,size=14,bold=true,lines=5)
                                Label(e.labels.details)
                                if(e.labels.showProgress)Progress(e.percent)
                            }
                        }
                    }
                    if(e.labels.action.isNotEmpty())item{
                        OutlinedButton({m.send(UiEvent.Control(e))},enabled=!m.busy){
                            Text(e.labels.action)
                        }
                    }
                }
                if(list.isEmpty()&&!m.busy)item{Label(if(basket)"Choose files in your library to keep them here during this session." else "No files available yet.")}
                if(list.isNotEmpty())item{Label("Save one file at a time. Keep Boxvi open until saving finishes.",lines=3)}
                items(list){choice->
                    val f=choice.media
                    val chosen=choice.selected
                    Column(Modifier.fillMaxWidth().background(chip,round(21)).padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
                        Label(f.name,color=colors.onSurface,size=14,bold=true,lines=4)
                        Label(amount(f.bytes))
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            if(f.playable)Button({m.send(UiEvent.Play(f))},enabled=!m.busy){Text("Play")}
                            OutlinedButton({save(f)},enabled=m.view.canSave){Text("Save")}
                            TextButton({m.send(UiEvent.Toggle(f))}){Text(if(chosen)"Remove" else "+ Basket")}
                        }
                    }
                }
            }
            "Add to TorBox"->{
                item{Choices(m.menu.sources,m.view.source){m.send(UiEvent.SelectSource(it))}}
                item{OutlinedTextField(input,{input=it},Modifier.fillMaxWidth(),label={Text(m.view.inputLabel)},shape=round(16),maxLines=4)}
                item{Label("This adds a transfer to your TorBox account. Your plan limits apply.",lines=3)}
                item{Button({m.send(UiEvent.Add(input))},Modifier.fillMaxWidth(),enabled=input.isNotBlank()&&!m.busy){Text("Add transfer")}}
            }
            "Sort & filter"->{
                items(m.menu.sorts){s->Pick(if(s=="Ready")"Ready only" else s,m.sort==s,Modifier.fillMaxWidth()){m.send(UiEvent.Sort(s))}}
                item{TextButton({m.send(UiEvent.ClearFilters)}){Text("Clear filters")}}
            }
            "Appearance"->{
                item{Label("Color theme",bold=true);Spacer(Modifier.height(9.dp));Choices(m.menu.themes,p.theme){m.send(UiEvent.Theme(it))}}
                item{Label("App icon",bold=true)}
                item{Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
                    listOf(false,true).forEach{v->
                        Column(Modifier.weight(1f).clip(round(24)).background(chip).border(if(v==p.cloud)2.dp else 0.dp,if(v==p.cloud)accent else Color.Transparent,round(24)).clickable{
                            if(v!=p.cloud)try{ctx.changeIcon(v);m.send(UiEvent.IconResult(v,true))}catch(ex:Exception){m.send(UiEvent.IconResult(v,false))}
                        }.padding(18.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)){
                            Brand(v,76);Label((if(v==p.cloud)"✓  " else "")+if(v)"Cloud" else "Boxvi",color=colors.onSurface,bold=true)
                        }
                    }
                }}
                item{ToggleRow("Poster grid","Switch off for a compact list.",p.grid){m.send(UiEvent.Grid(it))}}
            }
            "Privacy Policy"->items(paragraphs.drop(1)){paragraph->
                var focused by remember{mutableStateOf(false)}
                Text(paragraph.trim().removePrefix("## "),
                    modifier=Modifier.fillMaxWidth().onFocusChanged{focused=it.isFocused}
                        .background(if(focused)MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .focusable().padding(8.dp),
                    style=if(paragraph.startsWith("## "))MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
            }
            "License"->{
                item{Label("Boxvi · GNU GPL version 3 only",bold=true)}
                item{Text("Copyright © Boxvi contributors. This software comes without warranty. You can share and change it under the terms below. Boxvi branding is covered separately.")}
                item{OutlinedButton({
                    val intent=android.content.Intent(android.content.Intent.ACTION_VIEW,Uri.parse(ctx.getString(R.string.boxvi_source)))
                    try{ctx.startActivity(intent)}catch(e:Exception){m.send(UiEvent.Notice(ctx.getString(R.string.boxvi_source)))}
                }){Text("Get the source code")}}
                items(paragraphs){Text(it,style=MaterialTheme.typography.bodySmall)}
            }
            "Account"->{
                item{Info(R.drawable.ic_user,m.account?.email.orEmpty().ifBlank{"TorBox account"},uniffi.boxvi.planLabel(m.account?.expires.orEmpty()))}
                item{Label("Signing out clears your keys, basket and viewing progress from this session.",lines=4)}
                item{UpdateButton()}
                item{OutlinedButton({m.send(UiEvent.Disconnect)},enabled=m.view.canDisconnect){Text("Sign out")}}
            }
            "Player & media"->{
                item{ToggleRow("Continue watching","Show recently played files during this session.",p.cinema){m.send(UiEvent.Cinema(it))}}
                item{TextButton({m.send(UiEvent.ClearHistory)}){Text("Clear viewing history")}}
                item{Title("Movie and TV posters")}
                item{Label("Optional. Boxvi sends titles to TMDB to find posters. Your poster key follows your Remember me choice. Matches may be inaccurate.",lines=6)}
                item{Label("This product uses the TMDB API but is not endorsed or certified by TMDB.",lines=3)}
                if(!m.screen.posters){
                    item{OutlinedSecureTextField(posterKey,Modifier.fillMaxWidth(),label={Text("TMDB key or read token")},textObfuscationMode=TextObfuscationMode.Hidden)}
                    item{Button({m.send(UiEvent.Posters(posterKey.text.toString()))},enabled=posterKey.text.isNotBlank()){Text("Enable posters")}}
                }else item{Button({m.send(UiEvent.Posters(""))}){Text("Turn off posters")}}
            }
            "Device downloads"->{
                item{Label("Select Save on a file and choose its destination. Keep Boxvi open. If a transfer stops, remove the partial file and start again.",lines=5)}
                item{Button({m.send(UiEvent.Downloads)}){Text("View downloads")}}
            }
            "Activity updates"->item{ToggleRow("Refresh transfers","Every minute while viewing the first page in Activity.",p.auto){m.send(UiEvent.Auto(it))}}
            "Notifications"->{
                if(!m.busy&&m.news.isEmpty())item{Label("No notifications.")}
                items(m.news){n->Info(R.drawable.ic_bell,n.title,n.subtitle)}
            }
            else->if(field!=null)item{FieldEditor(m,field)}
        }
    }
}
