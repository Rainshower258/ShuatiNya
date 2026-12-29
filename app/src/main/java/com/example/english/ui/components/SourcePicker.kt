package com.example.english.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.english.ai.source.*
import kotlinx.coroutines.*

import com.example.english.data.repository.FilePreview
import com.example.english.data.repository.SourceFiles

@Composable
fun SourcePicker(words: Boolean = false, ai: Boolean = false, enabled: Boolean = true, onDocument: ((SourceDocumentManifest)->Unit)? = null, apply: (String)->Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var pages by remember { mutableStateOf("") }
    var pdf by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<FilePreview?>(null) }
    fun read(kind: String, files: List<Uri>) {
        if (files.isEmpty() || busy) return
        message = ""
        busy = true
        scope.launch {
            try { preview = SourceFiles.open(context,kind,files,pages,words,ai) }
            catch(e: CancellationException) { throw e }
            catch(e: java.nio.charset.CharacterCodingException) { message = "请将文件另存为 UTF-8 编码后再试" }
            catch(e: Exception) { message = e.message ?: "读取失败，请重新选取文件" }
            finally { busy = false }
        }
    }
    val textFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if(it!=null) read("txt",listOf(it)) }
    val pdfFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pages=""; pdf=it }
    val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { read("image",it) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick={textFile.launch(if(words) arrayOf("text/*","application/vnd.ms-excel","application/octet-stream") else arrayOf("text/plain"))},
                enabled=enabled && !busy, modifier=Modifier.weight(1f)) {Text(if(words) "选择 TXT / CSV / TSV 文件" else "TXT")}
            if (!words) {
                OutlinedButton(onClick={pdfFile.launch(arrayOf("application/pdf"))},enabled=enabled && !busy,modifier=Modifier.weight(1f)) {Text("PDF")}
                OutlinedButton(onClick={images.launch(arrayOf("image/*"))},enabled=enabled && !busy,modifier=Modifier.weight(1f)) {Text("截图")}
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotEmpty()) Text(message,color=MaterialTheme.colorScheme.error)
    }
    pdf?.let { uri ->
        AlertDialog(onDismissRequest={pdf=null}, title={Text("选择 PDF 页码")}, text={
            OutlinedTextField(pages,{pages=it}, label={Text("例如 1-5,8")}, supportingText={Text("留空读取整份，最多 20 页、10 MB")})
        }, confirmButton={TextButton(onClick={pdf=null;read("pdf",listOf(uri))}){Text("读取")}},
            dismissButton={TextButton(onClick={pdf=null}){Text("取消")}})
    }
    preview?.let { file ->
        var edited by remember(file) { mutableStateOf(file.text) }
        AlertDialog(onDismissRequest={preview=null}, title={Text("核对文件内容")}, text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(file.note)
                OutlinedTextField(edited,{edited=it},readOnly=ai && file.manifest!=null,
                    modifier=Modifier.fillMaxWidth(),maxLines=10,minLines=3)
                if(ai && file.manifest!=null) Text("填入后可按页修订，待核对页需单独确认。")
                Text("确认后替换输入框内容，尚未入库。",style=MaterialTheme.typography.bodySmall)
            }
        }, confirmButton={TextButton(onClick={if (ai && file.manifest!=null && onDocument!=null) onDocument(file.manifest)
            else apply(edited)
            preview=null},enabled=enabled && edited.isNotBlank()){Text("确认填入")}},
        dismissButton={TextButton(onClick={preview=null}){Text("取消")}})
    }
}
