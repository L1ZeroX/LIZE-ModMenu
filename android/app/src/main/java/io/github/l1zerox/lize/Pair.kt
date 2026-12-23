package io.github.l1zerox.lize

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private fun decode(source:LuminanceSource):Pairing {
    val bits=BinaryBitmap(HybridBinarizer(source))
    return Pairing.parse(QRCodeReader().decode(bits,mapOf(DecodeHintType.TRY_HARDER to true)).text)
}
internal fun readQr(ctx:Context,uri:Uri):Pairing{
    val source=ImageDecoder.createSource(ctx.contentResolver,uri)
    val bitmap=ImageDecoder.decodeBitmap(source){d,info,_->
        d.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        d.setTargetSampleSize((maxOf(info.size.width,info.size.height)/1800).coerceAtLeast(1))
    }
    val w=bitmap.width; val h=bitmap.height
    val pixels=IntArray(w*h)
    bitmap.getPixels(pixels,0,w,0,0,w,h)
    return decode(RGBLuminanceSource(w,h,pixels))
}
@Composable internal fun Scanner(cancel:()->Unit,found:(Pairing)->Unit){
    val ctx=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val view=remember{PreviewView(ctx)}
    var failed by remember{mutableStateOf(false)}
    AlertDialog(onDismissRequest=cancel,containerColor=Panel,title={Text("PCのQRを読み取る")},
        text={if(failed)Text("カメラが使えません。画像から登録してください。") else
            AndroidView(factory={view},modifier=Modifier.fillMaxWidth().height(298.dp))},
        confirmButton={TextButton(onClick=cancel){Text("閉じる")}})
    DisposableEffect(view,owner){
        val done=AtomicBoolean()
        val executor=Executors.newSingleThreadExecutor()
        val main=ContextCompat.getMainExecutor(ctx)
        val future=ProcessCameraProvider.getInstance(ctx)
        var provider:ProcessCameraProvider?=null
        future.addListener({
            if(!done.get())try{
                val cam=future.get();provider=cam
                val preview=Preview.Builder().build().apply{surfaceProvider=view.surfaceProvider}
                val reader=ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                reader.setAnalyzer(executor){frame->
                    try{
                        if(!done.get()){
                            val plane=frame.planes[0];val data=ByteArray(plane.buffer.remaining());plane.buffer.get(data)
                            val code=decode(PlanarYUVLuminanceSource(data,plane.rowStride,frame.height,0,0,frame.width,frame.height,false))
                            if(done.compareAndSet(false,true))main.execute{found(code)}
                        }
                    }catch(_:Exception){}finally{frame.close()}
                }
                cam.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,preview,reader)
            }catch(_:Exception){failed=true}
        },main)
        onDispose{done.set(true);provider?.unbindAll();executor.shutdown()}
    }
}
