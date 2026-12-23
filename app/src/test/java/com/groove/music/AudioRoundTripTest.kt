package com.groove.music
import com.google.crypto.tink.*
import com.google.crypto.tink.aead.*
import com.groove.music.data.*
import java.io.File
import java.nio.ByteBuffer
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.*
import org.junit.rules.TemporaryFolder

class AudioRoundTripTest {
    @get:Rule val folder = TemporaryFolder()
    @Test fun audioRoundTrip() {
        val bytes = ByteArray(1_329_627) { (it % 251).toByte() }
        val format = AudioFormat("https://fixture.googlevideo.com/audio".toHttpUrl(),bytes.size.toLong(),140,160000,"Tone","Groove",80.0,Long.MAX_VALUE,"audio/mp4")
        val source = AudioInput(format,0,format.bytes,bytes.copyOfRange(0,65536)) { from,end,_ ->
            Response.Builder().protocol(Protocol.HTTP_1_1).code(206).message("fixture")
                .request(Request.Builder().url(format.url).build()).header("Content-Range", "bytes $from-$end/${bytes.size}")
                .body(bytes.copyOfRange(from.toInt(),end.toInt()+1).toResponseBody("audio/mp4".toMediaType())).build()
        }
        AeadConfig.register()
        val key = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM).getPrimitive(RegistryConfiguration.get(),Aead::class.java)
        val keys = File(folder.root,"keys")
        val cache = folder.newFile()
        OfflineAudio(keys){key}.write(cache,"abcdefghijk") { out -> source.use { it.copyTo(out,65536) } }
        val dest = ByteBuffer.allocate(bytes.size)
        OfflineAudio(keys){key}.open(cache,"abcdefghijk").use { stream ->
            while (dest.hasRemaining()) check(stream.read(dest)>0)
        }
        Assert.assertArrayEquals(bytes,dest.array())
    }
}
