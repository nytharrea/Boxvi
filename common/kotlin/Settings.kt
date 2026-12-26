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

@Composable fun ToggleRow(t:String,desc:String,v:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().clip(round(17)).background(chip).clickable{change(!v)}.padding(horizontal=14.dp,vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Label(t,color=colors.onSurface,size=14,bold=true)
            if(desc!="")Label(desc,lines=3)
        }
        Switch(v,change)
    }
}
@Composable fun Settings(m:LibraryModel,p:Prefs){
    val term=m.query.trim()
    val root=m.section.isEmpty()
    val account=m.account
    val prefs=account?.settings
    val tv=LocalContext.current.packageName.endsWith(".tv")
    val groups=remember{uniffi.boxvi.settingGroups()}
    val device=remember(term){uniffi.boxvi.deviceMenu(term)}
    val results=remember(m.section,term){
        if(root && term.isBlank())emptyList() else uniffi.boxvi.findFields(m.section,term)
    }
    val scroll=rememberLazyListState()
    LaunchedEffect(m.settingsTab,m.section,term){scroll.scrollToItem(0)}
    LazyColumn(Modifier.widthIn(max=760.dp).fillMaxSize(),state=scroll,contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
        if(root && term.isBlank()){
            item{
                Row(Modifier.fillMaxWidth().clip(round(26)).background(Brush.horizontalGradient(listOf(Color(0xff0d415b),Color(0xff192735))))
                    .clickable{m.panel("Account")}.padding(17.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(13.dp)){
                    Brand(p.cloud,48)
                    Column(Modifier.weight(1f)){
                        Label("TorBox account",color=Color.White,size=16,bold=true)
                        Label(account?.email.orEmpty().ifBlank{"Connected"},color=Color(0xffc0d2eb))
                    }
                    Label("›",color=Color.White,size=20)
                }
            }
            item{Choices(listOf("TorBox","Device"),m.settingsTab){m.settingsTab=it}}
            if(m.settingsTab=="TorBox")items(groups){g->
                Info(R.drawable.ic_controls,g.panel,g.description){
                    m.closeSearch()
                    m.section=g.panel
                    if(prefs==null)m.accountInfo()
                }
            }
        }
        if(!root){
            item{Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Action(R.drawable.ic_back,"Back"){m.closeSearch();m.section=""}
                Title(m.section)
            }}
        }
        if(!root || term.isNotBlank()){
            if(prefs==null)item{Info(R.drawable.ic_user,"Load account settings","Get your current preferences from TorBox"){m.accountInfo()}}
            else items(results){field->
                val value=prefs[field.key]?.summary.orEmpty()
                Info(R.drawable.ic_controls,field.label,if(root)"${field.group}  ·  $value" else value){m.sheet="field/${field.key}"}
            }
            if(results.isEmpty() && (!root || device.isEmpty()))item{Label("No matching settings")}
        }
        if(root && (m.settingsTab=="Device" || term.isNotBlank())){
            if(tv && term.isBlank())item{
                Info(R.drawable.ic_stack,"Refresh library","Press Menu on your remote to refresh the current screen."){
                    m.navigate(0)
                    m.refreshCurrent()
                }
            }
            items(device){row->
                val icon=when(row.panel){
                    "Appearance"->R.drawable.ic_tiles
                    "Player & media"->R.drawable.ic_play
                    "Device downloads"->R.drawable.ic_save
                    "Activity updates"->R.drawable.ic_pulse
                    else->R.drawable.ic_stack
                }
                Info(icon,row.panel,row.description){m.panel(if(row.panel=="License and source code")"License" else row.panel)}
            }
        }
    }
}

@Composable fun FieldEditor(m:LibraryModel,f:Field){
    val value=m.account?.settings?.get(f.key)?:return
    val key=f.key
    val secret=remember(key){TextFieldState()}
    var text by remember(key){mutableStateOf(value.text)}
    var checked by remember(key){mutableStateOf(value.checked)}
    var chosen by remember(key){mutableStateOf(value.selected)}
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Label("${f.group}  ·  Changes apply to your TorBox account.",lines=3)
        if(f.kind=="boolean")ToggleRow(f.label,"",checked){checked=it}
        else if(f.choices.isNotEmpty()){
            f.choices.forEach{(id,label)->
                val on=id in chosen
                Pick((if(on)"✓  " else "")+label,on,Modifier.fillMaxWidth()){
                    if(f.multiple)chosen=if(on)chosen-id else chosen+id
                    else {chosen=listOf(id);text=id}
                }
            }
        } else if(f.secret) OutlinedSecureTextField(secret,Modifier.fillMaxWidth(),shape=round(17),
            textObfuscationMode=TextObfuscationMode.Hidden,label={Text("Enter a new value")})
        else OutlinedTextField(text,{text=it},Modifier.fillMaxWidth(),singleLine=true,shape=round(17),
            label={Text(if(key=="subscribed_email_segments")"Separate topics with commas" else f.label)})
        Button(onClick={
            m.edit(key,if(f.secret)secret.text.toString() else text,checked,chosen)
        },modifier=Modifier.fillMaxWidth(),enabled=!m.busy){Text("Save to TorBox")}
    }
}
