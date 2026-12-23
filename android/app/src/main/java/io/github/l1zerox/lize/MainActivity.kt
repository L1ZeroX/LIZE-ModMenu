package io.github.l1zerox.lize

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*

class MainActivity : ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Lize() }
    }
}

internal val Night=Color(0xFF0E0C19)
internal val Panel=Color(0xFF201B34)
internal val Cyan=Color(0xFF72DEFF)
internal val Pink=Color(0xFFFF85C7)
internal val Muted=Color(0xFFC4BDD7)
internal val Ink=Color(0xFFF9F6FF)
internal val Edge=Color(0xFF413856)
internal val Soft=RoundedCornerShape(16.dp)
internal val examples=listOf(Car("emerus","Super","Emerus"),Car("furia","Super","Furia"),Car("banshee","Sports","Banshee"),Car("buffalo","Sports","Buffalo"),Car("comet7","Sports","Comet S2"),Car("tempesta","Super","Tempesta"))
private val labels=mapOf("Super" to "スーパー","Sports" to "スポーツ","Sports Classics" to "クラシック",
    "Muscle" to "マッスル","Motorcycles" to "バイク","Bikes" to "バイク","Boats" to "ボート","Planes" to "飛行機",
    "Helicopters" to "ヘリ","SUVs" to "SUV","Sedans" to "セダン","Vans" to "バン","Off-road" to "オフロード",
    "Compacts" to "コンパクト","Emergency" to "緊急車両","Utility" to "作業車","Trucks" to "トラック")
internal fun category(s:String)=labels[s]?:s
private val actions=linkedMapOf("repair" to "車両を修理","wash" to "洗車","heal" to "体力を回復","clear" to "手配度を解除",
    "waypoint" to "目的地に移動","open" to "メニューを開く","close" to "メニューを閉じる")
@Composable internal fun Lize(){
    MaterialTheme(colorScheme=darkColorScheme(primary=Pink,secondary=Cyan,surface=Panel,background=Night,
        onPrimary=Night,onSurface=Ink,onBackground=Ink,onSurfaceVariant=Muted,outline=Edge)) {
        val ctx=LocalContext.current
        val prefs=remember{ctx.getSharedPreferences("ui",Context.MODE_PRIVATE)}
        val vault=remember{Vault(ctx)}
        var peer by remember{mutableStateOf(vault.read())}
        val bridge=remember(peer){peer?.let{Bridge(it)}}
        val scope=rememberCoroutineScope()
        val life=LocalLifecycleOwner.current
        val messages=remember{SnackbarHostState()}
        fun message(s:String){scope.launch{messages.currentSnackbarData?.dismiss();messages.showSnackbar(s)}}
        var page by remember{mutableIntStateOf(0)}
        var fav by remember{mutableStateOf(prefs.getStringSet("favs",emptySet())!!.toSet())}
        var wallpaper by remember{mutableStateOf(prefs.getString("art",null))}
        var state by remember(peer){mutableStateOf(State())}
        var cars by remember(peer){mutableStateOf(emptyList<Car>())}
        var issue by remember(peer){mutableStateOf("")}
        var sending by remember{mutableStateOf(false)}
        var confirm by remember{mutableStateOf(false)}
        var scanning by remember{mutableStateOf(false)}
        var checking by remember{mutableStateOf(false)}
        var refresh by remember{mutableIntStateOf(0)}
        val demo=peer==null
        fun register(v:Pairing){
            try{vault.save(v);peer=v;page=0;message("PCを登録しました")}
            catch(_:Exception){message("端末に鍵を保存できませんでした")}
        }
        val camera=rememberLauncherForActivityResult(RequestPermission()){ok->if(ok)scanning=true else message("QR画像からも登録できます")}
        val qr=rememberLauncherForActivityResult(GetContent()){uri->
            if(uri!=null)scope.launch{
                val code=runCatching{withContext(Dispatchers.IO){readQr(ctx,uri)}}.getOrNull()
                if(code!=null)register(code) else message("LIZEのQRを読み取れません。画像を大きくしてください")
            }
        }
        fun art(uri:Uri?){
            if(uri!=null)runCatching{ctx.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            val old=wallpaper
            wallpaper=uri?.toString()
            prefs.edit().putString("art",wallpaper).apply()
            if(old!=null&&old!=wallpaper)runCatching{ctx.contentResolver.releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION)}
        }
        val picker=rememberLauncherForActivityResult(OpenDocument()){if(it!=null)art(it)}
        LaunchedEffect(bridge,life,refresh){
            if(bridge==null)return@LaunchedEffect
            life.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
                var first=true
                while(isActive){
                    checking=true
                    try{
                        val next=withContext(Dispatchers.IO){bridge.status()}
                        if(first||cars.isEmpty()||state.session!=next.session)cars=withContext(Dispatchers.IO){bridge.cars()}
                        first=false;state=next;issue=""
                    }catch(e:Exception){
                        if(e is CancellationException)throw e
                        state=State();issue=problem(e)
                    }finally{checking=false}
                    delay(if(issue.isEmpty())3000 else 7000)
                }
            }
        }
        fun send(action:String,model:String=""){
            if(sending||bridge==null||!state.ready||action !in state.caps)return
            sending=true
            val snapshot=state
            scope.launch{
                try{
                    val reply=withContext(Dispatchers.IO){bridge.execute(snapshot,action,model)}
                    message((if(model.isNotEmpty())model+"  ·  " else "")+answer(reply))
                }catch(e:Exception){if(e !is CancellationException)message("送信結果が不明です。ゲーム画面を確認してください")}
                finally{delay(700);sending=false}
            }
        }
        if(scanning)Scanner({scanning=false}){scanning=false;register(it)}
        if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("マップの目的地へ移動しますか？")},
            text={Text("安全な場所にマーカーを設定してから実行してください。")},
            confirmButton={TextButton({confirm=false;send("waypoint")}){Text("移動する")}},
            dismissButton={TextButton({confirm=false}){Text("キャンセル")}})
        val status=when{
            demo->"未接続"
            issue.isNotEmpty()->"接続できません"
            state.ready->"接続中"
            state.bridge.isNotEmpty()->"ゲーム待機中"
            else->"接続中…"
        }
        BackHandler(enabled=page!=0&&!scanning&&!confirm){page=0}
        Scaffold(containerColor=Night,snackbarHost={SnackbarHost(messages)},bottomBar={
            Row(Modifier.fillMaxWidth().background(Color(0xFF181427)).navigationBarsPadding().height(67.dp),
                verticalAlignment=Alignment.CenterVertically){
                listOf("ガレージ","操作","設定").forEachIndexed{i,name->
                    Column(Modifier.weight(1f).fillMaxHeight().clickable{page=i},
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                        val tint=if(i==page)Pink else Muted
                        IconMark(i,tint,23)
                        Text(name,color=tint,fontSize=12.sp,fontWeight=FontWeight.Bold)
                    }
                }
            }
        }){inset->
            Box(Modifier.fillMaxSize().padding(inset).imePadding(),contentAlignment=Alignment.TopCenter){
                Wallpaper(wallpaper)
                BoxWithConstraints(Modifier.fillMaxSize().widthIn(max=840.dp)){
                    val compact=maxHeight<490.dp
                    Column(Modifier.align(Alignment.TopCenter).widthIn(max=760.dp).fillMaxHeight().fillMaxWidth().padding(horizontal=18.dp)){
                        Row(Modifier.fillMaxWidth().height(if(compact)48.dp else 65.dp),verticalAlignment=Alignment.CenterVertically){
                            Brand()
                            Spacer(Modifier.weight(1f))
                            Row(Modifier.clip(CircleShape).background(Panel).clickable{page=2}.padding(horizontal=13.dp,vertical=8.dp),
                                verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.size(7.dp).background(if(state.ready)Cyan else Pink,CircleShape))
                                Spacer(Modifier.width(7.dp)); Text(status,fontSize=12.sp,color=Ink)
                            }
                        }
                        when(page){
                            0->Garage(if(demo)examples else cars,fav,compact,demo,state.ready && "spawn" in state.caps && !sending,
                                wallpaper!=null,if(issue.isNotEmpty())issue else if(!state.ready)"PCでBridgeとゲームを起動してください" else "",
                                {page=2},{id->fav=if(id in fav)fav-id else fav+id;prefs.edit().putStringSet("favs",fav).apply()},
                                {send("spawn",it)})
                            1->Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=20.dp)){
                                Heading("QUICK ACTIONS","クイック操作")
                                Info(when{
                                    demo->"プレビューです。PCを登録すると対応する操作が表示されます。"
                                    issue.isNotEmpty()->issue
                                    !state.ready->"ゲームの操作ができるようになるまでお待ちください。"
                                    state.caps.none{it in actions}->"このアドオンではガレージから車両を呼び出せます。"
                                    else->"操作は現在のプレイヤーに反映されます。"
                                })
                                actions.filterKeys{demo||it in state.caps}.forEach{(id,name)->
                                    Button(onClick={if(id=="waypoint")confirm=true else send(id)},enabled=state.ready&&!sending,
                                        colors=ButtonDefaults.buttonColors(containerColor=Panel,contentColor=Ink,disabledContainerColor=Panel,disabledContentColor=Muted),
                                        shape=Soft,modifier=Modifier.padding(top=8.dp).fillMaxWidth().heightIn(min=56.dp)){
                                        Text(name,fontSize=16.sp);Spacer(Modifier.weight(1f));Text("›",color=if(state.ready)Cyan else Muted,fontSize=22.sp)
                                    }
                                }
                                if(demo)Primary("PCを登録する",true){page=2}
                            }
                            2->Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=18.dp)){
                                Heading("CONNECTION","PC接続")
                                if(peer==null){
                                    Info("PCとスマホでTailscaleを起動し、PCのLIZE Bridgeに表示したQRを読み取ってください。QRは本人専用です。")
                                }else{
                                    Info(if(issue.isEmpty())"LIZE Bridge "+state.bridge+"   /   "+(if(state.mode.isEmpty())"ゲーム待機中" else state.mode+" "+state.version) else issue)
                                    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                        TextButton({refresh++},enabled=!checking){Text("再接続")}
                                        TextButton({vault.clear();peer=null}){Text("PC登録を解除")}
                                    }
                                }
                                Primary("カメラでQRを読み取る",true){
                                    if(ctx.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)scanning=true
                                    else camera.launch(Manifest.permission.CAMERA)
                                }
                                OutlinedButton({qr.launch("image/*")},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("QR画像を選ぶ")}
                                Heading("AIRI NEON","外観")
                                Info("ヘッダーからメニューまで1枚の画像でつなぎます。画像は端末内だけで使用します。")
                                Row{
                                    TextButton({picker.launch(arrayOf("image/*"))}){Text("背景画像を選ぶ")}
                                    if(wallpaper!=null)TextButton({art(null)}){Text("元に戻す")}
                                }
                                UpdatePanel(::message)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Garage(cars:List<Car>,fav:Set<String>,compact:Boolean,demo:Boolean,enabled:Boolean,
    custom:Boolean,help:String,connect:()->Unit,favorite:(String)->Unit,spawn:(String)->Unit){
    var query by remember{mutableStateOf("")}
    var group by remember{mutableStateOf("")}
    var selected by remember{mutableStateOf("")}
    val options=remember(cars){cars.map{it.category}.distinct()}
    val shown=remember(cars,query,fav,group){cars.filter{
        (group.isEmpty()||(group=="★"&&it.id in fav)||it.category==group) &&
        (it.name.contains(query.trim(),true)||it.id.contains(query.trim(),true)||category(it.category).contains(query.trim(),true))
    }}
    val active=shown.firstOrNull{it.id==selected}?:shown.firstOrNull()
    val state=rememberLazyListState()
    LaunchedEffect(group,query){state.scrollToItem(0)}
    val search:@Composable ()->Unit={
        OutlinedTextField(query,{query=it.take(48)},singleLine=true,placeholder={Text("車名・モデルで検索",fontSize=14.sp)},
            leadingIcon={IconMark(3,Muted,19)},trailingIcon={if(query.isNotEmpty())TextButton({query=""}){Text("クリア")}},
            shape=Soft,keyboardOptions=KeyboardOptions(autoCorrectEnabled=false),modifier=Modifier.fillMaxWidth().padding(top=8.dp))
    }
    val list:@Composable ColumnScope.()->Unit={
        search()
        LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth().height(52.dp),
            verticalAlignment=Alignment.CenterVertically){
            items(listOf("","★")+options){id->
                val sel=id==group
                Text(when(id){""->"すべて  "+cars.size;"★"->"★  お気に入り";else->category(id)},
                    color=if(sel)Night else Muted,fontWeight=FontWeight.SemiBold,fontSize=13.sp,
                    modifier=Modifier.clip(CircleShape).background(if(sel)Cyan else Panel.copy(alpha=.82f)).clickable{group=id}
                        .padding(horizontal=15.dp,vertical=8.dp))
            }
        }
        if(shown.isEmpty())Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
            Info(when{cars.isEmpty()->"PCから車両一覧を取得します";group=="★"&&fav.isEmpty()->"車名の横の☆でお気に入りに追加";else->"該当する車両がありません"})
        }else LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=state,verticalArrangement=Arrangement.spacedBy(7.dp)){
            items(shown,key={it.id}){car->
                val sel=car.id==active?.id
                Row(Modifier.fillMaxWidth().clip(Soft).background(if(sel) Color(0xFF402744).copy(alpha=.88f) else Panel.copy(alpha=if(custom).72f else .96f))
                    .border(1.dp,if(sel)Pink else Edge.copy(alpha=.4f),Soft).clickable{selected=car.id}.heightIn(min=64.dp).padding(start=16.dp,end=4.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.size(9.dp).background(if(sel)Pink else Edge,CircleShape))
                    Column(Modifier.weight(1f).padding(start=14.dp,top=7.dp,bottom=7.dp)){
                        Text(car.name,color=Ink,fontWeight=FontWeight.Bold,fontSize=17.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(category(car.category)+"   /   "+car.id,color=Muted,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    IconButton({favorite(car.id)}){Text(if(car.id in fav)"★" else "☆",fontSize=23.sp,color=if(car.id in fav)Pink else Muted)}
                }
            }
        }
    }
    val button:@Composable ()->Unit={
        if(demo)Primary("PCを登録して使う",true,connect)
        else if(help.isNotEmpty())Primary(if(help.startsWith("PCに"))"接続を確認する" else "ゲーム待機中 ・ 接続設定",true,connect)
        else Primary(active?.let{it.name+" を呼び出す"}?:"車を選択してください",enabled&&active!=null){active?.let{spawn(it.id)}}
    }
    if(compact)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Column(Modifier.weight(.85f).fillMaxHeight().verticalScroll(rememberScrollState())){
            Hero(active,demo,custom);button()
        }
        Column(Modifier.weight(1f).fillMaxHeight(),content=list)
    }else Column(Modifier.fillMaxSize()){
        Hero(active,demo,custom);list();button()
    }
}
