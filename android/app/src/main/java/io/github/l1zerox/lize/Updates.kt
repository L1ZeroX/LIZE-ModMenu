package io.github.l1zerox.lize

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal const val repo="L1ZeroX/LIZE-ModMenu"
internal const val upstream="ACDevkit/Kerosene"
internal data class Update(val tag:String, val url:String, val sha:String, val size:Long)
internal fun versionCode(tag:String):Long{
    val parts=Regex("^v?(\\d{1,4})\\.(\\d{1,2})\\.(\\d{1,2})$").matchEntire(tag)?.groupValues?:return -1
    return parts[1].toLong()*10000+parts[2].toLong()*100+parts[3].toLong()
}
internal object Updates {
    private fun connection(link:String)=(URL(link).openConnection() as HttpsURLConnection).apply{
        connectTimeout=7000;readTimeout=18000
        setRequestProperty("User-Agent","LIZE-Android/"+BuildConfig.VERSION_NAME)
    }
    fun release(project:String):JSONObject{
        require(project==repo || project==upstream)
        val c=connection("https://api.github.com/repos/$project/releases/latest")
        try{return JSONObject(c.inputStream.bufferedReader().use{it.readText()})}finally{c.disconnect()}
    }
    fun candidate(j:JSONObject):Update?{
        val tag=j.getString("tag_name")
        val code=versionCode(tag)
        require(code>0 && !j.optBoolean("draft") && !j.optBoolean("prerelease"))
        if(code<=BuildConfig.VERSION_CODE) return null
        val assets=j.getJSONArray("assets")
        for(i in 0 until assets.length()){
            val asset=assets.getJSONObject(i)
            val name="LIZE-ModMenu-$tag.apk"
            if(asset.getString("name")!=name)continue
            val digest=asset.getString("digest")
            val url="https://github.com/$repo/releases/download/$tag/$name"
            val size=asset.getLong("size")
            require(asset.getString("browser_download_url")==url && digest.matches(Regex("sha256:[a-f0-9]{64}")) && size in 1000..67108864)
            return Update(tag,url,digest.substringAfter(':'),size)
        }
        error("APK not published")
    }
    fun fetch(ctx:Context,u:Update,onProgress:(Float)->Unit):File{
        val file=File(File(ctx.cacheDir,"updates").apply{mkdirs()},"LIZE.apk")
        val d=MessageDigest.getInstance("SHA-256")
        val c=connection(u.url)
        try{
            var count=0L
            c.inputStream.use{input->file.outputStream().use{output->
                val b=ByteArray(65536)
                while(true){
                    val n=input.read(b)
                    if(n<0)break
                    count+=n;require(count<=u.size)
                    output.write(b,0,n);d.update(b,0,n)
                    onProgress(count.toFloat()/u.size)
                }
            }}
            require(count==u.size && d.digest().hex()==u.sha)
            verify(ctx,file,u)
            return file
        }catch(e:Exception){file.delete();throw e}finally{c.disconnect()}
    }
    @Suppress("DEPRECATION")
    fun verify(ctx:Context,file:File,u:Update){
        val pm=ctx.packageManager
        val flags=PackageManager.GET_SIGNING_CERTIFICATES
        val current=pm.getPackageInfo(ctx.packageName,flags)
        val apk=requireNotNull(pm.getPackageArchiveInfo(file.absolutePath,flags))
        require(apk.packageName==ctx.packageName && apk.longVersionCode>current.longVersionCode && apk.longVersionCode==versionCode(u.tag))
        val existing=requireNotNull(current.signingInfo).apkContentsSigners.toSet()
        require(existing.isNotEmpty() && existing==requireNotNull(apk.signingInfo).apkContentsSigners.toSet())
    }
    fun install(ctx:Context,file:File,u:Update){
        if(!ctx.packageManager.canRequestPackageInstalls()){
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+ctx.packageName)))
            return
        }
        verify(ctx,file,u)
        val uri=FileProvider.getUriForFile(ctx,ctx.packageName+".updates",file)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
