package io.github.l1zerox.lize

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.*

@Composable internal fun UpdatePanel(message:(String)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var lookup by remember{mutableStateOf("")}
    var update by remember{mutableStateOf<Update?>(null)}
    var file by remember{mutableStateOf<File?>(null)}
    var busy by remember{mutableStateOf(false)}
    var progress by remember{mutableFloatStateOf(0f)}
    var kero by remember{mutableStateOf("")}
    Heading("UPDATES","アプリとPC版")
    Info("LIZE MOD MENU  v"+BuildConfig.VERSION_NAME+"   /   通信 v1")
    if(lookup.isNotBlank())Info(lookup)
    Primary(if(busy)"確認・処理中…" else "GitHubで更新を確認",!busy){
        busy=true;file=null;update=null;lookup="";progress=0f
        scope.launch{
            try{
                update=withContext(Dispatchers.IO){Updates.candidate(Updates.release(repo))}
                lookup=update?.let{"新しいバージョン  "+it.tag} ?:"アプリは最新版です"
            }catch(_:Exception){lookup="更新情報を取得できませんでした"}
            kero=runCatching{withContext(Dispatchers.IO){Updates.release(upstream).getString("tag_name")}}.getOrDefault("")
            busy=false
        }
    }
    update?.let{u->
        if(busy && progress>0)LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth())
        if(file==null)Primary("更新をダウンロード  ·  "+u.tag,!busy){
            busy=true
            scope.launch{
                try{
                    file=withContext(Dispatchers.IO){Updates.fetch(ctx,u){progress=it}}
                    lookup="署名を確認しました。Androidの画面で更新を承認してください。"
                }catch(_:Exception){lookup="ダウンロードまたは検証に失敗しました。更新は実行していません。"}
                finally{busy=false}
            }
        }else Primary("Androidで更新する",true){
            runCatching{
                if(!ctx.packageManager.canRequestPackageInstalls())lookup="このアプリからのインストールを許可し、戻ってもう一度押してください。"
                Updates.install(ctx,file!!,u)
            }.onFailure{message("インストーラーを起動できませんでした")}
        }
    }
    Info("PC版はゲームを終了してから更新してください。Keroseneの対応操作は接続時に確認します。")
    for((path,label) in listOf(repo to "PC版の配布ページ",upstream to "Kerosene  $kero")){
        TextButton({runCatching{ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/$path/releases/latest")))}
            .onFailure{message("ブラウザを開けませんでした")}}){Text(label+"  ↗")}
    }
}
