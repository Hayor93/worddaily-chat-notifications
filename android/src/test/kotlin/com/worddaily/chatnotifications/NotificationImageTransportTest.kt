package com.worddaily.chatnotifications
import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationImageTransportTest {
 private class Response(val code:Int=200,val mime:String="image/png",val body:ByteArray=byteArrayOf(),val length:Int=body.size):HttpsURLConnection(URL("https://storage.googleapis.com/worddaily-93695.firebasestorage.app/image")) {
  var opened=false;var disconnected=false;var closed=false
  override fun connect()=Unit
  override fun disconnect(){disconnected=true}
  override fun usingProxy()=false
  override fun getResponseCode()=code
  override fun getContentType()=mime
  override fun getContentLength()=length
  override fun getInputStream():InputStream{opened=true;return object:ByteArrayInputStream(body){override fun close(){closed=true;super.close()}}}
  override fun getCipherSuite()="fixture"
  override fun getLocalCertificates():Array<Certificate>?=null
  override fun getServerCertificates():Array<Certificate> = emptyArray()
 }
 @Test fun redirectsAndNonImageTypesAreRejectedWithoutReading(){for(r in listOf(Response(code=302),Response(mime="text/html"),Response(mime="image/svg+xml"))){assertNull(NotificationImageLoader.readConnection(r){true});assertFalse(r.opened);assertTrue(r.disconnected);assertFalse(r.instanceFollowRedirects)}}
 @Test fun declaredAndStreamedOversizeAreRejected(){val declared=Response(length=1024*1024+1);assertNull(NotificationImageLoader.readConnection(declared){true});assertFalse(declared.opened);val streamed=Response(body=ByteArray(1024*1024+1),length=-1);assertNull(NotificationImageLoader.readConnection(streamed){true});assertTrue(streamed.closed);assertTrue(streamed.disconnected)}
 @Test fun cancellationDoesNotReadOrCacheAnImage(){val r=Response();assertNull(NotificationImageLoader.readConnection(r){false});assertFalse(r.opened);assertTrue(r.disconnected)}
 @Test fun decodedPictureIsBoundedCircularAndNoCredentialsAreAdded(){val b=Bitmap.createBitmap(40,20,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.BLUE)};val out=ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);val r=Response(body=out.toByteArray());val decoded=NotificationImageLoader.readConnection(r){true}!!;assertEquals(96,decoded.width);assertEquals(96,decoded.height);assertEquals(0,Color.alpha(decoded.getPixel(0,0)));assertTrue(Color.alpha(decoded.getPixel(48,48))>0);assertNull(r.getRequestProperty("Authorization"));assertEquals(4000,r.connectTimeout);assertEquals(4000,r.readTimeout);assertTrue(r.closed);assertTrue(r.disconnected)}
}
