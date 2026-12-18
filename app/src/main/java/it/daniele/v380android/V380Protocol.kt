package it.daniele.v380android
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.*
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

data class CameraConfig(val host:String,val port:Int,val deviceId:Long,val username:String,val password:String)
data class LoginResult(val ticket:Long,val version:Int)
data class Segment(val id:Long,val type:Int,val start:Long,val end:Long)
class V380Exception(message:String):Exception(message)
object V380Protocol {
 private val appKey="macrovideo+*#!^@".toByteArray(); private val random=SecureRandom()
 private fun le(n:Int)=ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
 private fun pkcs7(d:ByteArray):ByteArray{val p=16-d.size%16;return d+ByteArray(p){p.toByte()}}
 private fun aes(k:ByteArray,d:ByteArray):ByteArray=Cipher.getInstance("AES/ECB/NoPadding").run{init(Cipher.ENCRYPT_MODE,SecretKeySpec(k,"AES"));doFinal(d)}
 private fun envelope(p:String):ByteArray{val a="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";val rk=ByteArray(16){a[random.nextInt(a.length)].code.toByte()};val once=aes(appKey,pkcs7(p.toByteArray()));val twice=aes(rk,pkcs7(once));return ByteArray(64).also{rk.copyInto(it);twice.copyInto(it,16,0,minOf(twice.size,48))}}
 private fun exact(s:Socket,n:Int):ByteArray{val b=ByteArray(n);var o=0;while(o<n){val x=s.getInputStream().read(b,o,n-o);if(x<0)throw EOFException();o+=x};return b}
 fun login(c:CameraConfig):LoginResult{val q=le(520);q.putInt(0,1167);q.putInt(4,120);q.put(8,31);q.putInt(9,10);q.putInt(13,c.deviceId.toInt());q.position(17);q.put(SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US).format(Date()).toByteArray());q.position(49);q.put(c.username.toByteArray().take(31).toByteArray());q.position(81);q.put(envelope(c.password));Socket().use{s->s.connect(InetSocketAddress(c.host,c.port),8000);s.soTimeout=8000;s.tcpNoDelay=true;s.getOutputStream().write(q.array());val r=ByteBuffer.wrap(exact(s,256)).order(ByteOrder.LITTLE_ENDIAN);val cmd=r.getInt(0);val res=r.getInt(4);if(cmd!=1168)throw V380Exception("Risposta login inattesa: $cmd");if(res!=1001)throw V380Exception(when(res){1011->"Username rifiutato";1012->"Password rifiutata";1018->"Device ID rifiutato";else->"Login fallito: $res"});return LoginResult(r.getInt(13).toLong() and 0xffffffffL,r.get(12).toInt() and 255)}}
 fun listRecordings(c:CameraConfig,t:Long,day:String):List<Segment>{val (y,m,d)=day.split("-").map{it.toInt()};val q=le(128);q.putInt(0,361);q.putInt(4,c.deviceId.toInt());q.putInt(8,t.toInt());listOf(14 to y,16 to m,18 to d,34 to y,36 to m,38 to d,40 to 23,42 to 59,44 to 59).forEach{q.putShort(it.first,it.second.toShort())};q.putInt(58,1);Socket().use{s->s.connect(InetSocketAddress(c.host,c.port),8000);s.soTimeout=8000;val out=s.getOutputStream();out.write(q.array());val ack=ByteBuffer.wrap(exact(s,32)).order(ByteOrder.LITTLE_ENDIAN);if(ack.getInt(0)!=461)throw V380Exception("Ricerca SD rifiutata");if(ack.getInt(4)!=1)return emptyList();val seg=mutableListOf<Segment>();repeat(500){val a=le(32);a.putInt(0,362);a.putInt(4,c.deviceId.toInt());a.putInt(8,t.toInt());out.write(a.array());val b=ByteBuffer.wrap(exact(s,512)).order(ByteOrder.LITTLE_ENDIAN);if(b.getInt(0)!=462)return seg.sortedBy{it.start};val flag=b.getShort(4).toInt() and 65535;val count=minOf(b.getShort(6).toInt() and 65535,38);repeat(count){i->val o=8+i*13;val id=b.getInt(o).toLong() and 0xffffffffL;val ty=b.get(o+4).toInt() and 255;val st=b.getInt(o+5).toLong() and 0xffffffffL;val en=b.getInt(o+9).toLong() and 0xffffffffL;if(id!=0L&&en>st)seg+=Segment(id,ty,st,en)};if(flag==12)return seg.sortedBy{it.start}};return seg.sortedBy{it.start}}}
}
