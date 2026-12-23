package io.github.l1zerox.lize

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w412dp-h892dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LizeTest{
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private fun shot(name:String){
        ui.waitForIdle()
        val out=File("build/reports/lize/$name.png")
        out.parentFile.mkdirs()
        val bitmap=ui.runOnIdle {
            val v=ui.activity.window.decorView
            Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
        }
        out.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
    }
    @Test fun garage(){
        ui.onAllNodesWithText("Emerus").assertCountEquals(2)
        shot("garage")
        ui.onNodeWithText("Furia").performClick()
        ui.onAllNodesWithText("Furia").assertCountEquals(2)
        ui.onNodeWithText("操作").performClick()
        ui.onNodeWithText("車両を修理").assertIsNotEnabled()
        shot("actions")
        ui.onNodeWithText("設定").performClick()
        ui.onNodeWithText("QR画像を選ぶ").assertExists()
        shot("settings")
    }
    @Test @Config(qualifiers="w800dp-h360dp-land-xhdpi") fun compact(){
        ui.onNodeWithText("PCを登録して使う").assertExists()
        shot("landscape")
    }
    @Test fun validation(){
        val a="a".repeat(64)
        val b="b".repeat(64)
        val text="LIZE1|100.71.3.1|$a|$b"
        assertEquals(text,Pairing.parse(text).encode())
        for(bad in listOf("192.168.0.2","100.128.0.1","100.71.3.1@host","example.com")){
            assertTrue(runCatching{Pairing.parse(text.replace("100.71.3.1",bad))}.isFailure)
        }
        assertEquals(10203L,versionCode("v1.2.3"))
        assertTrue(versionCode("v4.0.0-beta")<0)
        val asset=JSONObject().put("name","LIZE-ModMenu-v2.0.0.apk").put("size",12000)
            .put("digest","sha256:"+a).put("browser_download_url","https://github.com/$repo/releases/download/v2.0.0/LIZE-ModMenu-v2.0.0.apk")
        val test=JSONObject().put("tag_name","v2.0.0").put("assets",org.json.JSONArray().put(asset))
        assertEquals("v2.0.0",Updates.candidate(test)?.tag)
        asset.put("browser_download_url","https://invalid.example/file")
        assertTrue(runCatching{Updates.candidate(test)}.isFailure)
        test.put("tag_name","v0.1.0")
        assertNull(Updates.candidate(test))
    }
}
