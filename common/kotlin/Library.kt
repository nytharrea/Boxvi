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
import android.graphics.BitmapFactory
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.layout.ContentScale
import kotlin.random.Random

@Composable fun Cover(m:LibraryModel,e:Entry,mod:Modifier,compact:Boolean=false) {
    val posters=m.screen.posters
    val photo by produceState<ImageBitmap?>(null,posters,e.uid){
        value=null
        if(posters){
            val b=m.artwork(e)
            if(b.isNotEmpty()) value=withContext(Dispatchers.Default){BitmapFactory.decodeByteArray(b,0,b.size)?.asImageBitmap()}
        }
    }
    val seed=e.title.hashCode().and(Int.MAX_VALUE)
    val palette=listOf(
        listOf(0xff8d331e,0xffffa144,0xff521d25,0xff2b1018),
        listOf(0xff073551,0xff63d6de,0xff17516b,0xff082232),
        listOf(0xff282449,0xffe0b1cf,0xff7e476f,0xff27193b),
        listOf(0xff125872,0xff93f1c3,0xff236358,0xff0a2930),
        listOf(0xff211c43,0xff636da3,0xff25284d,0xff10152c)
    )[seed%5].map{Color(it)}
    Box(mod.background(palette[0])){
        val image=photo
        if(image!=null)Image(image,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else {
            Canvas(Modifier.fillMaxSize()){
                val w=size.width;val h=size.height
                val rand=Random(seed)
                drawRect(Brush.verticalGradient(listOf(palette[0],palette[1],palette[2])))
                val sun=Offset(w*(.32f+rand.nextFloat()*.36f),h*.34f)
                drawCircle(Brush.radialGradient(listOf(Color(0xffffefbe),Color.Transparent),sun,w*.46f),w*.46f,sun)
                drawCircle(Color(0xffffefcc),w*(.12f+rand.nextFloat()*.09f),sun)
                repeat(68){drawCircle(Color.White.copy(alpha=rand.nextFloat()*.65f),w*.0026f,Offset(rand.nextFloat()*w,rand.nextFloat()*h*.5f))}
                if(seed%5==4){
                    drawCircle(palette[3],w*.235f,sun)
                    for(i in 0..7)drawLine(Color(0xfff8dba1).copy(alpha=.8f-i*.07f),Offset(0f,sun.y+w*.14f+i*w*.008f),Offset(w,sun.y-w*.18f+i*w*.008f),w*.006f)
                }
                repeat(4){layer->
                    val path=Path().apply{
                        moveTo(0f,h)
                        for(i in 0..60){
                            val x=i/60f
                            val peak=kotlin.math.abs(kotlin.math.sin((x*5+layer*2+seed%9).toDouble())).toFloat()
                            lineTo(w*x,h*(.53f+layer*.085f-peak*.14f+rand.nextFloat()*.04f))
                        }
                        lineTo(w,h);close()
                    }
                    drawPath(path,if(layer<2)palette[2].copy(alpha=.58f+layer*.24f)else palette[3].copy(alpha=if(layer==2).78f else 1f))
                }
                repeat(90){
                    val x=rand.nextFloat()*w
                    val y=h*(.77f-.14f*kotlin.math.abs(x/w-.5f))
                    val t=h*rand.nextFloat()*.16f
                    drawPath(Path().apply{moveTo(x,y-t);lineTo(x-t*.16f,y);lineTo(x+t*.16f,y);close()},palette[3])
                }
                drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color(0xcc060911)),startY=h*.56f))
            }
            if(!compact)Text(e.display.uppercase(),Modifier.align(Alignment.BottomCenter).padding(horizontal=9.dp,vertical=21.dp),
                fontSize=15.sp,lineHeight=19.sp,letterSpacing=1.sp,fontWeight=FontWeight.Bold,textAlign=androidx.compose.ui.text.style.TextAlign.Center,color=Color.White,maxLines=3,overflow=TextOverflow.Ellipsis)
        }
        if(!compact) Label(e.quality,Modifier.align(Alignment.TopStart).padding(9.dp).background(Color(0xbd050911),round(16)).padding(horizontal=9.dp,vertical=3.dp),Color.White,10,true)
    }
}
@Composable fun Progress(value:Int){
    Box(Modifier.fillMaxWidth().height(5.dp).background(chip, CircleShape)){
        Box(Modifier.fillMaxHeight().fillMaxWidth(value.coerceIn(0,100)/100f).background(accent,CircleShape))
    }
}
@Composable fun LibraryScreen(m:LibraryModel,p:Prefs){
    val query=m.query
    val category=m.category
    val sort=m.sort
    val rows = produceState<List<Entry>>(emptyList(),m.revision,query,category,sort){
        value=m.rows(query,category,sort)
    }.value
    val history=m.watched
    val wide=LocalConfiguration.current.screenWidthDp>=700
    val grid=p.grid
    val scroll=rememberLazyGridState()
    LaunchedEffect(m.query,m.category,m.sort){scroll.scrollToItem(0)}
    LazyVerticalGrid(if(grid)GridCells.Adaptive(if(wide)175.dp else 142.dp) else GridCells.Fixed(if(wide)2 else 1),
        Modifier.fillMaxSize(),state=scroll,contentPadding=PaddingValues(14.dp,10.dp,14.dp,100.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp),horizontalArrangement=Arrangement.spacedBy(11.dp)){
        item(span={GridItemSpan(maxLineSpan)}){
            Column(verticalArrangement=Arrangement.spacedBy(16.dp)){
                if(m.searching)OutlinedTextField(m.query,{m.query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text("Search loaded files")},shape=round(28),trailingIcon={IconButton({m.query="";m.searching=false}){Glyph(R.drawable.ic_close,"Close search")}})
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        listOf("All","Movies","Series","Anime","Other").forEach{Pick(it,m.category==it){m.category=it}}
                    }
                    Action(R.drawable.ic_controls,"Sort and filter"){m.panel("Sort & filter")}
                }
                if(history.isNotEmpty()&&m.query.isBlank()&&p.cinema){
                    Label("Continue watching",size=13,bold=true)
                    LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        items(history.size){idx->
                            val watch=history[idx]
                            Row(Modifier.width(237.dp).clip(round(24)).background(tile).clickable{m.play(watch.media)}.padding(10.dp),verticalAlignment=Alignment.CenterVertically){
                                Cover(m,watch.media.entry,Modifier.size(47.dp,60.dp).clip(round(14)),true)
                                Column(Modifier.weight(1f).padding(start=10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                    Label(watch.media.entry.display,color=colors.onSurface,bold=true,lines=1)
                                    Label("${(watch.duration-watch.at+59999)/60000} min left",size=11)
                                    Progress((100L*watch.at/watch.duration).toInt())
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    Label("My TorBox files (${rows.size})",Modifier.weight(1f),size=13,bold=true)
                    Pick("Grid",grid){p.grid=true;p.persist()}
                    Pick("List",!grid){p.grid=false;p.persist()}
                }
            }
        }
        if(rows.isEmpty()&&!m.busy)item(span={GridItemSpan(maxLineSpan)}){
            Info(R.drawable.ic_stack,if(m.screen.total==0)"Your library is empty" else "No matches","Try a different filter or add a link.")}
        items(rows.size){idx->
            val e=rows[idx]
            val ep=e.episode.ifEmpty{null}
            val sub=listOfNotNull(ep?:e.added.take(4).ifEmpty{null},e.size,if(e.status=="Ready")null else "${e.percent}%").joinToString("  ·  ")
            if(grid)Column(Modifier.fillMaxWidth().clip(round(23)).background(tile).clickable{m.open(e)}){
                Cover(m,e,Modifier.fillMaxWidth().aspectRatio(.78f))
                Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Label(e.display,color=colors.onSurface,size=14,bold=true,lines=1)
                    Label(sub,size=11,lines=1)
                    if(e.status!="Ready")Progress(e.percent)
                }
            } else FileRow(m,e)
        }
        if(m.more)item(span={GridItemSpan(maxLineSpan)}){OutlinedButton({m.load(true)},enabled=!m.busy){Text("Load more")}}
    }
}
@Composable fun FileRow(m:LibraryModel,e:Entry){
    Row(Modifier.fillMaxWidth().clip(round(22)).background(tile).clickable{m.open(e)}.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Cover(m,e,Modifier.size(55.dp,73.dp).clip(round(15)),true)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
            Label(e.display,color=colors.onSurface,size=14,bold=true)
            Label("${e.source} · ${e.size}"+if(e.speed>0)" · ${amount(e.speed)}/s" else "")
            if(e.status!="Ready") Progress(e.percent)
            Label(e.status+if(e.status!="Ready")"  ${e.percent}%" else "",color=accent,size=11,bold=true)
        }
        Label("›",size=21)
    }
}

@Composable fun ActivityScreen(m:LibraryModel){
    val filter=m.active
    val data by produceState<List<Entry>>(emptyList(),m.revision,filter){value=m.transfers(filter)}

    LazyColumn(Modifier.widthIn(max=760.dp).fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Title("Activity")}
        item{Choices(listOf("Transfers","Cloud","RSS","Device"),m.activityTab){m.switchFeed(it)}}
        when(m.activityTab){
            "Transfers"->{
                item{
                    Column(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff093650),Color(0xff1b2634))),round(26)).padding(20.dp)){
                        Label("${m.screen.downloading} downloading",color=Color.White,size=22,bold=true)
                        Label("${amount(m.screen.speed)}/s   ·   ${m.screen.ready} ready",color=Color(0xffa6e8ea),size=14)
                    }
                }
                item{Choices(listOf("All","Active","Ready","Other"),m.active){m.active=it}}
                items(data){FileRow(m,it)}
                if(data.isEmpty())item{Label("No transfers here.")}
                if(m.more)item{OutlinedButton({m.load(true)}){Text("Load more")}}
            }
            "Device"-> item{
                val f=m.saving
                Info(R.drawable.ic_save,f?.name?:"Device downloads",m.screen.deviceMessage.ifBlank{"Choose a file from your library and tap Save."})
                if(f!=null){
                    Label("${amount(m.written)} of ${amount(f.bytes)}",Modifier.padding(10.dp))
                    if(f.bytes>0)Progress((100.0*m.written/f.bytes).toInt())
                    Label("Keep Boxvi open until the download finishes.",Modifier.padding(12.dp))
                    OutlinedButton({m.cancelSave()}){Text("Stop saving")}
                }
            }
            else->{
                val cloud=m.activityTab=="Cloud"
                val list=if(cloud)m.screen.cloud else m.screen.feeds
                if(list.isEmpty()&&!m.busy)item{Label(if(cloud)"No cloud transfers." else "No RSS feeds.")}
                items(list){r->Info(if(cloud)R.drawable.ic_cloudline else R.drawable.ic_pulse,r.title.ifBlank{m.activityTab},r.subtitle)}
            }
        }
    }
}
