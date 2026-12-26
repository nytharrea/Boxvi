package app.boxvi.android

import android.content.ContentResolver
import android.net.Uri
import java.io.OutputStream
import uniffi.boxvi.FileDestination

// The document picker grants a content URI, which may have no filesystem path.
class AndroidDestination(private val resolver:ContentResolver,private val uri:Uri,private val onProgress:(Long)->Unit):FileDestination,AutoCloseable{
    private var output:OutputStream?=null
    override fun progress(bytes:Long)=onProgress(bytes)
    override fun write(bytes:ByteArray):Boolean = try {
        val stream=output ?: checkNotNull(resolver.openOutputStream(uri,"wt")).also{output=it}
        stream.write(bytes)
        true
    } catch(e:Exception){false}

    override fun finish():Boolean = try {
        output?.close()
        output=null
        true
    } catch(e:Exception){false}

    override fun close(){finish()}
}
