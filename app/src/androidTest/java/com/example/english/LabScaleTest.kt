package com.example.english
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.example.english.ai.source.OfflineOcrRunner
import java.io.File
import org.json.JSONObject
import org.junit.Test

class LabScaleTest {
    @Test fun compareReadability(){
        val inst=InstrumentationRegistry.getInstrumentation()
        val ctx=inst.targetContext
        val assets=inst.context.assets
        val report=JSONObject()
        val file=File(ctx.cacheDir,"lab-scale.pdf")
        assets.open("lab/scan.pdf").use{input->file.outputStream().use{input.copyTo(it)}}
        OfflineOcrRunner().use { ocr->
            fun bench(name:String, bmp:Bitmap) {
                val data=JSONObject()
                for(width in listOf(720,900,1080,1200,1440,1600,1900)) {
                    val b=Bitmap.createScaledBitmap(bmp,width,bmp.height*width/bmp.width,true)
                    val result=ocr.recognize(b)
                    data.put(width.toString(),JSONObject().put("text",result.text).put("confidence",result.confidence.mean))
                    if(b!==bmp)b.recycle()
                }
                bmp.recycle()
                report.put(name,data)
            }
            PdfRenderer(ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)).use{pdf->
                for(i in 0..1)pdf.openPage(i).use{page->
                    val bmp=Bitmap.createBitmap(1600,810,Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bench((i+6).toString(),bmp)
                }
            }
            for((i,n) in listOf("screen.png","screen.jpg").withIndex())bench((i+8).toString(),assets.open("lab/$n").use{BitmapFactory.decodeStream(it)!!})
        }
        file.delete()
        File(ctx.filesDir,"scales.json").writeText(report.toString())
    }
}
