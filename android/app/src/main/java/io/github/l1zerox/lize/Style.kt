package io.github.l1zerox.lize

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

@Composable internal fun Wallpaper(uri:String?){
    val ctx=LocalContext.current
    val image by produceState<ImageBitmap?>(null,uri){
        value=null
        if(uri!=null)value=withContext(Dispatchers.IO){runCatching{
            val src=ImageDecoder.createSource(ctx.contentResolver,Uri.parse(uri))
            ImageDecoder.decodeBitmap(src){d,info,_->
                d.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                d.setTargetSampleSize((max(info.size.width,info.size.height)/1600).coerceAtLeast(1))
            }.asImageBitmap()
        }.getOrNull()}
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF201834),Night,Night)))){
        image?.let{
            Image(it,null,contentScale=ContentScale.Crop,alignment=Alignment.TopCenter,modifier=Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Night.copy(.70f),.2f to Night.copy(.20f),
                .36f to Night.copy(.64f),1f to Night.copy(.8f))))
        }
    }
}
@Composable internal fun Brand(){
    Row(verticalAlignment=Alignment.CenterVertically){
        Canvas(Modifier.size(34.dp)){
            fun mark(c:Color,vararg points:Int){
                val p=Path()
                for(i in points.indices step 2){
                    val x=points[i]*size.width/100;val y=points[i+1]*size.height/100
                    if(i==0)p.moveTo(x,y)else p.lineTo(x,y)
                }
                p.close();drawPath(p,c)
            }
            mark(Pink,26,9,45,9,23,72,46,72,39,90,0,90)
            mark(Cyan,53,9,100,9,94,26,61,62,40,62,74,25,48,25)
            mark(Cyan,52,72,85,72,79,90,46,90)
        }
        Spacer(Modifier.width(10.dp))
        Column{
            Text("LIZE",fontSize=22.sp,lineHeight=22.sp,fontStyle=FontStyle.Italic,fontWeight=FontWeight.Black,letterSpacing=3.sp,color=Ink)
            Text("MOD MENU",fontSize=9.sp,lineHeight=11.sp,letterSpacing=2.sp,color=Cyan,fontWeight=FontWeight.Bold)
        }
    }
}
@Composable internal fun Hero(car:Car?,demo:Boolean,custom:Boolean){
    Box(Modifier.fillMaxWidth().height(155.dp).clip(RoundedCornerShape(22.dp))
        .border(1.dp,Color(0xFF9E7EBF).copy(.35f),RoundedCornerShape(22.dp))){
        if(!custom)Skyline()
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Night.copy(.91f),.52f to Night.copy(.37f),1f to Night.copy(.04f))))
        Column(Modifier.padding(horizontal=18.dp,vertical=16.dp).fillMaxHeight()){
            Text(if(demo)"GARAGE    /    プレビュー" else "GARAGE    /    選択中",color=Cyan,fontSize=11.sp,letterSpacing=1.sp,fontWeight=FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(car?.name?:"Garage",fontWeight=FontWeight.Black,color=Ink,fontStyle=FontStyle.Italic,
                fontSize=29.sp,lineHeight=33.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.fillMaxWidth(.83f))
            Text(car?.let{category(it.category)+"   ·   "+it.id}?:"LIZE MOD MENU",color=Pink,fontWeight=FontWeight.Bold,fontSize=13.sp)
        }
    }
}
@Composable private fun Skyline(){
    Canvas(Modifier.fillMaxSize()){
        val w=size.width;val h=size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF232550),Color(0xFF743675),Color(0xFFEA638D),Color(0xFF1E173E))))
        val sun=Offset(w*.73f,h*.42f)
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFD5AA),Pink),0f,h*.65f),h*.355f,sun)
        for(i in 0..6)drawRect(Color(0xFFB84281),Offset(sun.x-h*.4f,h*(.34f+i*.055f)),Size(h*.8f,h*(.006f+.002f*i)))
        for(i in 0..43){
            val x=i*w/42; val y=h*(.38f+.19f*abs(sin(i*21.75f)))
            drawRect(if(i%3==0)Color(0xFF423262) else Color(0xFF332754),Offset(x,y),Size(w/40,h*.34f))
            for(j in 1..5)if((i+j)%3!=0)drawRect(if(i%2==0)Cyan else Pink,Offset(x+w*.005f,y+j*h*.032f),Size(w*.008f,h*.009f))
        }
        drawRect(Brush.verticalGradient(listOf(Color(0xFF563574),Color(0xFF160F2C)),h*.63f,h),Offset(0f,h*.63f),Size(w,h*.4f))
        for(i in 0..15)drawLine(Pink.copy(.36f),Offset(w*.73f,h*.62f),Offset(w*(i*.18f-.6f),h),1.4f)
        for(i in 1..6)drawLine(Cyan.copy(.29f),Offset(0f,h*(.63f+i*i*.011f)),Offset(w,h*(.63f+i*i*.011f)),1.6f)
        val scale=min(w/380f,h/160f)
        translate(w*.707f,h*.71f){scale(scale,Offset.Zero){
            fun line(c:Color,sw:Float,vararg points:Int){
                val p=Path();p.moveTo(points[0].toFloat(),points[1].toFloat())
                for(i in 2 until points.size step 2)p.lineTo(points[i].toFloat(),points[i+1].toFloat())
                if(sw==0f){p.close();drawPath(p,c)}else drawPath(p,c,style=Stroke(sw,cap=StrokeCap.Round,join=StrokeJoin.Round))
            }
            drawOval(Pink.copy(alpha=.56f),Offset(-84f,16f),Size(173f,10f))
            line(Color(0xFF0F0B20),0f,-95,9,-91,-5,-60,-13,-15,-34,33,-34,62,-18,91,-13,96,10,85,18,-76,20)
            line(Color(0xFF494680),0f,-55,-12,-13,-30,29,-30,48,-16)
            line(Cyan,1.7f,-96,5,-90,-6,-55,-14,-15,-34,33,-34,59,-18,89,-14)
            line(Pink,2f,-86,14,43,12,93,7)
            line(Color(0xFF261333),0f,1,-32,6,-13,13,-13,5,-32)
            line(Ink,3f,-90,-2,-65,-4,-62,-1)
            line(Pink,3.6f,71,-6,91,-7)
            line(Cyan,1.2f,-30,-5,36,-10,24,7,-30,10)
            for(x in listOf(-54f,60f)){
                drawCircle(Night,16f,Offset(x,9f))
                drawCircle(Color(0xFF68528C),11f,Offset(x,9f),style=Stroke(2f))
                drawCircle(Cyan,8f,Offset(x,9f),style=Stroke(1f))
                drawCircle(Muted,3f,Offset(x,9f))
            }
        }}
    }
}
@Composable internal fun IconMark(id:Int,c:Color,dp:Int){
    Canvas(Modifier.size(dp.dp)){
        val s=size.width/24f
        scale(s,Offset.Zero){
            fun line(vararg coords:Int){
                val p=Path();p.moveTo(coords[0].toFloat(),coords[1].toFloat())
                for(i in 2 until coords.size step 2)p.lineTo(coords[i].toFloat(),coords[i+1].toFloat())
                drawPath(p,c,style=Stroke(1.85f,cap=StrokeCap.Round,join=StrokeJoin.Round))
            }
            when(id){
                0->{line(3,18,3,12,6,5,18,5,21,12,21,18,3,18);line(4,11,20,11);line(6,14,8,14);line(16,14,18,14);line(5,18,5,20);line(19,18,19,20)}
                1->line(14,2,4,14,11,14,10,22,20,9,13,9,14,2)
                2->for(i in 0..2){val y=i*7+5;val x=if(i==1)16 else 8;line(3,y,x-3,y);line(x+3,y,21,y);drawCircle(c,2.4f,Offset(x.toFloat(),y.toFloat()),style=Stroke(1.8f))}
                else->{drawCircle(c,7.5f,Offset(10f,10f),style=Stroke(2f));line(16,16,22,22)}
            }
        }
    }
}
@Composable internal fun Primary(label:String,enabled:Boolean,onClick:()->Unit){
    Button(onClick,enabled=enabled,shape=Soft,colors=ButtonDefaults.buttonColors(containerColor=Pink,contentColor=Night,disabledContainerColor=Panel,disabledContentColor=Muted),
        modifier=Modifier.fillMaxWidth().padding(vertical=10.dp).heightIn(min=54.dp)){
        Text(label,fontSize=16.sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
    }
}
@Composable internal fun Heading(title:String,label:String){
    Spacer(Modifier.height(13.dp))
    Text(title,fontSize=11.sp,letterSpacing=1.7.sp,color=Cyan,fontWeight=FontWeight.Bold)
    Text(label,fontSize=23.sp,fontWeight=FontWeight.Bold,color=Ink)
    Spacer(Modifier.height(8.dp))
}
@Composable internal fun Info(text:String){
    Text(text,color=Muted,lineHeight=21.sp,fontSize=14.sp)
}
