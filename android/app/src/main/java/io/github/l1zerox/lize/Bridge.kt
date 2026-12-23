package io.github.l1zerox.lize

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.*
import org.json.JSONArray
import org.json.JSONObject

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
internal class Pairing private constructor(val host: String, val pin: String, val secret: String) {
    fun encode() = "LIZE1|$host|$pin|$secret"
    companion object {
        fun parse(text: String): Pairing {
            val p = text.trim().split('|')
            require(p.size == 4 && p[0] == "LIZE1")
            val octets = p[1].split('.').map { it.toInt() }
            require(octets.size == 4 && octets[0]==100 && octets[1] in 64..127 &&
                octets.all { it in 0..255 } && octets.joinToString(".")==p[1])
            require(p.drop(2).all { it.matches(Regex("[a-f0-9]{64}")) })
            return Pairing(p[1], p[2], p[3])
        }
    }
}
internal class Vault(ctx: Context) {
    private val prefs=ctx.getSharedPreferences("bridge",Context.MODE_PRIVATE)
    private val alias="lize.pair.1"
    private fun key(): SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(alias,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }
    fun save(p:Pairing) {
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,key())
        prefs.edit().putString("sealed",Base64.encodeToString(c.iv+c.doFinal(p.encode().toByteArray()),Base64.NO_WRAP)).apply()
    }
    fun read():Pairing? {
        val data=prefs.getString("sealed",null) ?: return null
        return runCatching {
            val bytes=Base64.decode(data,Base64.NO_WRAP)
            val c=Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes,0,12))
            Pairing.parse(String(c.doFinal(bytes,12,bytes.size-12)))
        }.getOrNull()
    }
    fun clear(){ prefs.edit().remove("sealed").apply() }
}
internal data class Car(val id:String, val category:String, val name:String)
internal data class State(val session:String="",val mode:String="",val version:String="",val ready:Boolean=false,
    val caps:Set<String> = emptySet(), val bridge:String="")
internal class Bridge(private val peer:Pairing) {
    private val trust = object:X509TrustManager {
        override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
        override fun checkClientTrusted(c:Array<X509Certificate>,s:String){throw CertificateException()}
        override fun checkServerTrusted(c:Array<X509Certificate>,s:String){
            val leaf=c.firstOrNull()?:throw CertificateException()
            leaf.checkValidity()
            if(MessageDigest.getInstance("SHA-256").digest(leaf.encoded).hex()!=peer.pin)
                throw CertificateException("Unexpected PC certificate")
        }
    }
    private val factory=SSLContext.getInstance("TLS").apply {init(null,arrayOf(trust),null)}.socketFactory
    private fun call(path:String,body:JSONObject?=null):String {
        val req=URL("https://${peer.host}:18768/v1/$path").openConnection() as HttpsURLConnection
        try{
            req.sslSocketFactory=factory
            req.instanceFollowRedirects=false
            req.connectTimeout=3500; req.readTimeout=6000
            req.setRequestProperty("Authorization","Bearer ${peer.secret}")
            if(body!=null) {
                val bytes=body.toString().toByteArray()
                req.requestMethod="POST"; req.doOutput=true
                req.setRequestProperty("Content-Type","application/json")
                req.setFixedLengthStreamingMode(bytes.size)
                req.outputStream.use{it.write(bytes)}
            }
            if(req.responseCode==403) throw SecurityException()
            val stream=if(req.responseCode==200) req.inputStream else req.errorStream
            return requireNotNull(stream).bufferedReader().use{it.readText()}
        }finally{req.disconnect()}
    }
    fun status():State{
        val data=JSONObject(call("status"))
        if(data.getInt("Protocol")!=1) throw UnsupportedOperationException()
        val caps=data.getJSONArray("Caps")
        return State(data.getString("Session"),data.getString("Mode"),data.getString("Version"),
            data.getBoolean("Ready"),(0 until caps.length()).map{caps.getString(it)}.toSet(),data.getString("Bridge"))
    }
    fun cars():List<Car>{
        val data=JSONArray(call("cars"))
        return (0 until data.length()).map{
            val d=data.getJSONObject(it)
            Car(d.getString("Model"),d.getString("Category"),d.getString("Title"))
        }
    }
    fun execute(state:State,action:String,model:String=""):String {
        require(state.ready && action in state.caps)
        val req=JSONObject().put("Action",action).put("Model",model).put("Session",state.session)
            .put("ID",UUID.randomUUID().toString().replace("-","").take(24))
        return JSONObject(call("command",req)).getString("result")
    }
}
internal fun problem(e:Throwable)=when(e){
    is SSLException,is SecurityException -> "認証できません。PCのQRを再登録してください"
    is UnsupportedOperationException -> "通信方式が変わりました。更新を確認してください"
    else -> "PCに接続できません。TailscaleとLIZE Bridgeを確認してください"
}
internal fun answer(s:String)=when(s){
    "queued" -> "ゲームが操作を受け付けました"
    "ok" -> "操作を実行しました"
    "no_vehicle" -> "乗り物に乗ってから操作してください"
    "no_waypoint" -> "先にマップで目的地を設定してください"
    "busy" -> "処理中です。少し待ってからお試しください"
    "invalid_model" -> "この車両は現在のゲームで使用できません"
    "not_ready" -> "プレイヤーの読み込みを待っています"
    "unsupported" -> "このメニューでは使えない操作です"
    "duplicate" -> "重複した操作を停止しました"
    else -> "応答を確認できません。ゲーム画面を確認してください"
}
