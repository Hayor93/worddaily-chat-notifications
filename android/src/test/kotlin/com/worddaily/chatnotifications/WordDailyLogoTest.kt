package com.worddaily.chatnotifications

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.content.ContextCompat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WordDailyLogoTest {
 @Test fun ownerMarkRetainsTopBarWAndCurvedDWithTransparentBackground(){
  val drawable=ContextCompat.getDrawable(RuntimeEnvironment.getApplication(),R.drawable.ic_worddaily_chat_notification)!!
  val bitmap=Bitmap.createBitmap(1024,1024,Bitmap.Config.ARGB_8888)
  drawable.setBounds(0,0,1024,1024);drawable.draw(Canvas(bitmap))
  assertEquals(0,Color.alpha(bitmap.getPixel(0,0)))
  assertTrue(Color.alpha(bitmap.getPixel(100,170))>0) // owner's long top bar
  assertTrue(Color.alpha(bitmap.getPixel(150,619))>0) // W descending left stroke
  assertTrue(Color.alpha(bitmap.getPixel(1000,509))>0) // outer D
  assertTrue(Color.alpha(bitmap.getPixel(450,864))>0) // lower D tail
  assertEquals(0,Color.alpha(bitmap.getPixel(750,619))) // opening stays transparent
 }
}
