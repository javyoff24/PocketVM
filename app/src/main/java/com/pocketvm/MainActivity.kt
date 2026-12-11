package com.pocketvm

import android.content.*
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image as ImageIcon
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextSnippet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.security.MessageDigest

private val Navy = Color(0xFF17212B)
private val Blue = Color(0xFF3978F6)
private val Background = Color(0xFFF5F7FA)
private val Muted = Color(0xFF788391)

data class ClipEntry(
    val id: Long, val kind: String, val title: String, val content: String,
    val mime: String, val filePath: String, val created: Long, val pinned: Boolean
)

class ClipStore(context: Context) : SQLiteOpenHelper(context, "clipmaster.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE clips(id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, mime TEXT NOT NULL, file_path TEXT NOT NULL, created INTEGER NOT NULL, pinned INTEGER NOT NULL DEFAULT 0, fingerprint TEXT NOT NULL)")
        db.execSQL("CREATE INDEX clips_created ON clips(pinned DESC, created DESC)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    fun add(kind: String, title: String, content: String, mime: String = "", path: String = ""): Long {
        val fingerprint = MessageDigest.getInstance("SHA-256").digest("$kind|$content|$path".toByteArray()).joinToString("") { "%02x".format(it) }
        readableDatabase.rawQuery("SELECT id FROM clips WHERE fingerprint=? AND created>?", arrayOf(fingerprint, (System.currentTimeMillis()-2500).toString())).use {
            if (it.moveToFirst()) return it.getLong(0)
        }
        val values = ContentValues().apply {
            put("kind",kind); put("title",title); put("content",content); put("mime",mime)
            put("file_path",path); put("created",System.currentTimeMillis()); put("pinned",0); put("fingerprint",fingerprint)
        }
        return writableDatabase.insert("clips",null,values)
    }
    fun all(query: String = "", filter: String = "All"): List<ClipEntry> {
        val rows = mutableListOf<ClipEntry>()
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (query.isNotBlank()) { where += "(title LIKE ? OR content LIKE ?)"; args += "%$query%"; args += "%$query%" }
        if (filter != "All") { where += "kind=?"; args += filter }
        val sql = "SELECT id,kind,title,content,mime,file_path,created,pinned FROM clips" +
            if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ") +
            " ORDER BY pinned DESC, created DESC"
        readableDatabase.rawQuery(sql,args.toTypedArray()).use { c ->
            while(c.moveToNext()) rows += ClipEntry(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getLong(6),c.getInt(7)==1)
        }
        return rows
    }
    fun pin(id: Long, value: Boolean) { writableDatabase.execSQL("UPDATE clips SET pinned=? WHERE id=?", arrayOf(if(value) 1 else 0,id)) }
    fun delete(id: Long) { writableDatabase.delete("clips","id=?", arrayOf(id.toString())) }
}

class MainActivity : ComponentActivity() {
    private lateinit var store: ClipStore
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ClipStore(this)
        handleIncoming(intent)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary=Blue, background=Background, surface=Color.White, onSurface=Navy)) { ClipMasterApp(store) } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleIncoming(intent) }
    override fun onResume() { super.onResume(); importClipboard() }
    private fun handleIncoming(intent: Intent?) {
        if (intent == null) return
        try {
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    val uri = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
                    val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                    if (uri != null) importUri(uri) else if (!text.isNullOrBlank()) store.add(if(text.startsWith("http")) "Link" else "Text", "Shared text", text)
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    val list = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") (intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM))
                    list?.forEach { importUri(it) }
                }
            }
        } catch (_: Exception) {}
    }
    private fun importClipboard() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return
            val item = clip.getItemAt(0)
            val uri = item.uri
            if (uri != null) importUri(uri)
            else item.coerceToText(this)?.toString()?.takeIf { it.isNotBlank() }?.let {
                store.add(if(it.startsWith("http://") || it.startsWith("https://")) "Link" else "Text","Copied text",it)
            }
        } catch (_: Exception) {}
    }
    private fun importUri(uri: Uri) {
        try {
            val mime = contentResolver.getType(uri) ?: "application/octet-stream"
            val name = contentResolver.query(uri,null,null,null,null)?.use { c ->
                val ix=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if(ix>=0 && c.moveToFirst()) c.getString(ix) else null
            } ?: "Shared file"
            val ext = name.substringAfterLast('.', "")
            val target = File(filesDir,"clips").apply { mkdirs() }
            val dest = File(target, "clip_${System.currentTimeMillis()}_${name.replace(Regex("[^A-Za-z0-9._-]"),"_")}")
            contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } } ?: return
            val kind = if(mime.startsWith("image/")) "Image" else "File"
            store.add(kind,name,"",mime,dest.absolutePath)
        } catch (_: Exception) {}
    }
}

@Composable
private fun ClipMasterApp(store: ClipStore) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var showAdd by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val clipboard = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    val entries = remember(refresh,query,filter) { store.all(query,filter) }

    DisposableEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            try {
                val clip = clipboard.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val item = clip.getItemAt(0)
                    item.uri?.let { uri ->
                        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val name = "Clipboard attachment"
                        val file = File(context.filesDir,"clips").apply { mkdirs() }
                        val dest = File(file,"clip_${System.currentTimeMillis()}")
                        context.contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it) } }
                        store.add(if(mime.startsWith("image/")) "Image" else "File",name,"",mime,dest.absolutePath)
                        refresh++
                    } ?: item.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }?.let {
                        store.add(if(it.startsWith("http")) "Link" else "Text","Copied text",it); refresh++
                    }
                }
            } catch (_: Exception) {}
        }
        clipboard.addPrimaryClipChangedListener(listener)
        onDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }

    Scaffold(
        containerColor = Background,
        floatingActionButton = { FloatingActionButton(onClick={showAdd=true},containerColor=Blue,contentColor=Color.White) { Icon(Icons.Outlined.Add,"Add") } }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.fillMaxWidth().background(Color.White).padding(start=20.dp,end=20.dp,top=22.dp,bottom=16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ClipMaster",fontSize=27.sp,fontWeight=FontWeight.Bold,color=Navy)
                        Text("Your personal clipboard",fontSize=13.sp,color=Muted)
                    }
                    Surface(shape=RoundedCornerShape(14.dp),color=Color(0xFFEEF3FF)) {
                        Icon(Icons.Outlined.FolderOpen,null,tint=Blue,modifier=Modifier.padding(12.dp).size(22.dp))
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().background(Background,RoundedCornerShape(15.dp)).padding(horizontal=13.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Search,null,tint=Muted)
                    Spacer(Modifier.width(9.dp))
                    BasicTextField(value=query,onValueChange={query=it},modifier=Modifier.weight(1f),singleLine=true,decorationBox={ inner -> if(query.isEmpty()) Text("Search saved clips...",color=Muted); inner() })
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    listOf("All","Text","Image","Link","File").forEach { item ->
                        FilterChip(selected=filter==item,onClick={filter=item},label={Text(item)},shape=RoundedCornerShape(12.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("${entries.size} saved items",fontWeight=FontWeight.SemiBold,color=Navy)
                Spacer(Modifier.weight(1f))
                TextButton(onClick={
                    val clip=clipboard.primaryClip
                    if(clip!=null && clip.itemCount>0) {
                        val value=clip.getItemAt(0).coerceToText(context)?.toString()
                        if(!value.isNullOrBlank()) { store.add(if(value.startsWith("http")) "Link" else "Text","Saved from clipboard",value); refresh++; message="Saved from clipboard" }
                        else message="Open the app's Share menu to save images and files."
                    } else message="Clipboard is empty"
                }) { Icon(Icons.Outlined.ContentCopy,null); Spacer(Modifier.width(5.dp)); Text("Save clipboard") }
            }
            if(entries.isEmpty()) {
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                    Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.padding(32.dp)) {
                        Surface(shape=RoundedCornerShape(24.dp),color=Color(0xFFEAF0FF)) { Icon(Icons.Outlined.TextSnippet,null,tint=Blue,modifier=Modifier.padding(20.dp).size(36.dp)) }
                        Spacer(Modifier.height(14.dp))
                        Text("Nothing saved yet",fontSize=18.sp,fontWeight=FontWeight.SemiBold,color=Navy)
                        Spacer(Modifier.height(5.dp))
                        Text("Copy text or share a photo or file to ClipMaster.",color=Muted)
                    }
                }
            } else {
                LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=100.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    items(entries,key={it.id}) { entry ->
                        ClipCard(entry,
                            onCopy={
                                if(entry.kind=="Text" || entry.kind=="Link") clipboard.setPrimaryClip(ClipData.newPlainText("ClipMaster",entry.content))
                                else if(entry.filePath.isNotBlank()) {
                                    val file=File(entry.filePath)
                                    val uri=androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".provider",file)
                                    val share=Intent(Intent.ACTION_SEND).apply { type=entry.mime.ifBlank{"*/*"}; putExtra(Intent.EXTRA_STREAM,uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                    context.startActivity(Intent.createChooser(share,"Share file"))
                                }
                                message="Copied / opened"
                            },
                            onPin={store.pin(entry.id,!entry.pinned);refresh++},
                            onDelete={store.delete(entry.id);File(entry.filePath).takeIf{it.exists()}?.delete();refresh++}
                        )
                    }
                }
            }
        }
    }
    if(showAdd) AlertDialog(
        onDismissRequest={showAdd=false},title={Text("Save a text")},
        text={ OutlinedTextField(value=draft,onValueChange={draft=it},label={Text("Text or link")},minLines=3) },
        confirmButton={ TextButton(onClick={ if(draft.isNotBlank()){store.add(if(draft.startsWith("http")) "Link" else "Text","Added manually",draft.trim());refresh++;draft="";showAdd=false} }) { Text("Save") } },
        dismissButton={ TextButton(onClick={showAdd=false}) { Text("Cancel") } }
    )
    message?.let { AlertDialog(onDismissRequest={message=null},title={Text("ClipMaster")},text={Text(it)},confirmButton={TextButton(onClick={message=null}){Text("OK")}}) }
}

@Composable
private fun ClipCard(entry: ClipEntry,onCopy:()->Unit,onPin:()->Unit,onDelete:()->Unit) {
    val context= LocalContext.current
    Card(shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=Color.White),elevation=CardDefaults.cardElevation(defaultElevation=1.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Surface(shape=RoundedCornerShape(9.dp),color=Color(0xFFEEF3FF)) {
                    val icon=when(entry.kind) { "Image"->Icons.Outlined.ImageIcon; "Link"->Icons.Outlined.Link; "File"->Icons.Outlined.Description; else->Icons.Outlined.TextSnippet }
                    Icon(icon,null,tint=Blue,modifier=Modifier.padding(8.dp).size(18.dp))
                }
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold,color=Navy)
                    Text(DateUtils.getRelativeTimeSpanString(entry.created).toString(),fontSize=11.sp,color=Muted)
                }
                if(entry.pinned) Icon(Icons.Outlined.PushPin,null,tint=Blue,modifier=Modifier.size(17.dp))
            }
            Spacer(Modifier.height(10.dp))
            if(entry.kind=="Image" && entry.filePath.isNotBlank()) {
                val bitmap=remember(entry.filePath) { BitmapFactory.decodeFile(entry.filePath) }
                if(bitmap!=null) Image(bitmap.asImageBitmap(),contentDescription=entry.title,modifier=Modifier.fillMaxWidth().heightIn(max=210.dp))
                else Text("Image saved",color=Muted)
            } else if(entry.kind=="File") {
                Text(entry.title,color=Muted,maxLines=2,overflow=TextOverflow.Ellipsis)
            } else {
                Text(entry.content,color=Navy,maxLines=5,overflow=TextOverflow.Ellipsis,fontSize=14.sp)
            }
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick=onCopy) { Icon(Icons.Outlined.ContentCopy,null); Spacer(Modifier.width(4.dp)); Text(if(entry.kind=="Text"||entry.kind=="Link") "Copy" else "Share") }
                TextButton(onClick=onPin) { Icon(Icons.Outlined.PushPin,null); Text(if(entry.pinned) "Unpin" else "Pin") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick=onDelete) { Icon(Icons.Outlined.DeleteOutline,"Delete",tint=Muted) }
            }
        }
    }
}
