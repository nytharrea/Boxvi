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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import uniffi.boxvi.Entry
import kotlinx.coroutines.*
import androidx.compose.ui.text.input.VisualTransformation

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
    var selected by remember{mutableStateOf("Overview")}
    var term by remember{mutableStateOf("")}
    val groups=listOf("Stremio","Notifications","Cloud services","WebDAV","Web player","Downloads","Dashboard")
    val account=m.account
    val prefs=account?.settings
    val local=listOf("Appearance" to "App icon, theme and layout","Player & media" to "Movie posters and continue watching",
        "Device downloads" to "Save location and transfer status","Activity updates" to "Automatic refresh","Account & privacy" to "Session and sign out")
    val names=listOf("Appearance","Player & media","Device downloads","Activity updates","Account")
    val icons=listOf(R.drawable.ic_tiles,R.drawable.ic_play,R.drawable.ic_save,R.drawable.ic_pulse,R.drawable.ic_lock)
    val results=remember(m.section,term){uniffi.boxvi.findFields(m.section,term)}
    LazyColumn(Modifier.widthIn(max=760.dp).fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
        item{
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                if(m.section.isNotBlank())Action(R.drawable.ic_back,"Back"){m.section=""}
                Title(m.section.ifBlank{"Settings"})
            }
        }
        if(m.section==""){
            item{OutlinedTextField(term,{term=it},Modifier.fillMaxWidth(),shape=round(30),singleLine=true,placeholder={Text("Search settings…")},leadingIcon={Glyph(R.drawable.ic_search)},trailingIcon={if(term!="")IconButton({term=""}){Glyph(R.drawable.ic_close,"Clear")}})}
            if(term.isBlank())item{Choices(listOf("Overview","TorBox","Device"),selected){selected=it}}
            if(selected=="Overview"&&term.isBlank()){
                item{
                    Row(Modifier.fillMaxWidth().clip(round(26)).background(Brush.horizontalGradient(listOf(Color(0xff0d415b),Color(0xff192735)))).clickable{m.panel("Account")}.padding(17.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(13.dp)){
                        Brand(p.cloud,48)
                        Column(Modifier.weight(1f)){
                            Label("TorBox account",color=Color.White,size=16,bold=true)
                            Label(account?.email.orEmpty().ifBlank{"Connected"},color=Color(0xffc0d2eb))
                        }
                        Label("›",color=Color.White,size=20)
                    }
                }
                item{Row(horizontalArrangement=Arrangement.spacedBy(9.dp)){
                    listOf("TorBox settings","Device downloads").forEachIndexed{i,t->
                        Column(Modifier.weight(1f).clip(round(22)).background(tile).clickable{if(i==0)selected="TorBox" else m.panel(t)}.padding(15.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Glyph(if(i==0)R.drawable.ic_cloudline else R.drawable.ic_save,size=24,color=accent)
                            Label(t,color=colors.onSurface,size=13,bold=true)
                            Label(if(i==0)"7 categories" else if(m.saving!=null)"Saving a file" else "Choose where to save",size=11)
                        }
                    }
                }}
            }
            if(selected!="TorBox"||term.isNotBlank()){
                item{Label("YOUR APP",Modifier.padding(top=8.dp),bold=true)}
                if("License and source code".contains(term,true))item{
                    Info(R.drawable.ic_stack,"License and source code","Boxvi and the GNU GPL"){m.panel("License")}
                }
                local.forEachIndexed{i,r->if((r.first+" "+r.second).contains(term,true))item{Info(icons[i],r.first,r.second){m.panel(names[i])}}}
            }
            if(term.isBlank()&&selected!="Device"){
                item{Label("TORBOX",Modifier.padding(top=8.dp),bold=true)}
                items(groups){g->Info(R.drawable.ic_controls,g,fields.filter{it.group==g}.take(2).joinToString(" · "){it.label}){
                    m.section=g;if(prefs==null)m.accountInfo()
                }}
            }
        }
        if(m.section.isNotBlank()||term.isNotBlank()){
            if(prefs==null)item{Info(R.drawable.ic_refresh,"Load account settings","Get your current preferences from TorBox"){m.accountInfo()}}
            else items(results){f->
                val s=prefs[f.key]?.summary.orEmpty()
                Info(R.drawable.ic_controls,f.label,if(term.isNotBlank())"${f.group}  ·  $s" else s){m.sheet="field/${f.key}"}
            }
        }
    }
}

@Composable fun FieldEditor(m:LibraryModel,f:Field){
    val value=m.account?.settings?.get(f.key)?:return
    val key=f.key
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
        } else OutlinedTextField(text,{text=it},Modifier.fillMaxWidth(),singleLine=true,shape=round(17),
            visualTransformation=if(f.secret) PasswordVisualTransformation() else VisualTransformation.None,
            label={Text(if(f.secret)"Enter a new value" else if(key=="subscribed_email_segments")"Separate topics with commas" else f.label)})
        Button(onClick={
            m.edit(key,text,checked,chosen)
        },modifier=Modifier.fillMaxWidth(),enabled=!m.busy){Text("Save to TorBox")}
    }
}
