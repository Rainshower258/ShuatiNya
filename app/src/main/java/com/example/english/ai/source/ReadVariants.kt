package com.example.english.ai.source

import android.graphics.Bitmap
import com.example.english.data.parser.LocalText

/** Recognize noisy, labeled questions at multiple resolutions. Keep intact
 * lines from real readings, never synthesize individual characters or answers. */
fun OfflineOcrRunner.readForReview(bitmap: Bitmap): OcrOutcome {
    val base = recognize(bitmap)
    if (!base.confidence.low || bitmap.width < 720 || base.text.length > 5000) return base
    val variants = mutableListOf<List<String>>()
    fun fields(text: String) = LocalText.questions(text).lines()
        .filterNot { it == "<Q>" || it == "</Q>" || it.isBlank() }
    val rawLines = base.text.lines()
    val original = fields(base.text)
    if (original.none { it.startsWith("题目：") } || original.size != base.text.lines().size) return base
    for (scale in listOf(.75f, .9f, 1.1875f, .675f)) {
        val w=(bitmap.width*scale).toInt()
        val h=(bitmap.height*scale).toInt()
        if (w*h>4_500_000 || h<32) continue
        val image=Bitmap.createScaledBitmap(bitmap,w,h,true)
        try {
            val lines=fields(recognize(image).text)
            if (lines.size==original.size) variants.add(lines)
        } finally { if (image !== bitmap) image.recycle() }
    }
    if (variants.size<2) return base
    val chosen=original.mapIndexed { i,line ->
        val label=line.substringBefore('：')
        if ((label!="题目" && label !in listOf("选项A","选项B","选项C","选项D")) || line.length>150) {
            return@mapIndexed rawLines[i]
        }
        val reads = variants.map { it[i] }.filter { it.startsWith("$label：") && it.length in 4..150 }
        if (reads.size<2) return@mapIndexed rawLines[i]
        val candidates=reads + line
        val scores=candidates.distinct().associateWith { a -> candidates.sumOf { distance(a.trim(),it.trim()) } }
        val best=scores.minBy { it.value }
        if(best.value<scores.getValue(line)) best.key else rawLines[i]
    }
    return base.copy(text=chosen.joinToString("\n"))
}

private fun distance(a:String,b:String):Int {
    if(a==b)return 0
    val row=IntArray(b.length+1){it}
    for (i in a.indices) {
        var above=row[0]
        row[0]=i+1
        for(j in b.indices){
            val next=row[j+1]
            row[j+1]=minOf(row[j]+1,next+1,above+if(a[i]==b[j])0 else 1)
            above=next
        }
    }
    return row.last()
}
