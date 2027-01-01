package com.pravinraj.mylittleuniverse

import android.content.ContentResolver
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import android.net.Uri
import android.graphics.BitmapFactory
import android.widget.VideoView
import android.widget.MediaController
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val API = "https://my-little-universe-api.pravin15raj.workers.dev"
private const val WEB_CLIENT_ID = "1027685675822-hfdiqpcqkop2h7vnhujjaaic1spklqv2.apps.googleusercontent.com"
private val Ink = Color(0xFF190D17)
private val Plum = Color(0xFF301322)
private val Rose = Color(0xFFD99BB0)
private val Gold = Color(0xFFF0C6A5)
private val Cream = Color(0xFFFFE8D8)

private data class CollectionInfo(val id: String, val icon: String, val title: String, val subtitle: String)
private val collections = listOf(
    CollectionInfo("photos", "▧", "Our Photographs", "Moments frozen in time"),
    CollectionInfo("songs", "♫", "Our Melodies", "Songs that remind me of you"),
    CollectionInfo("videos", "▷", "Little Films", "Memories in motion"),
    CollectionInfo("voice", "♩", "Your Voice", "My favourite sound"),
    CollectionInfo("letters", "♡", "Love Letters", "Words I keep forever"),
    CollectionInfo("files", "▤", "Secret Treasures", "Our precious files"),
    CollectionInfo("days", "✧", "Special Days", "Dates written in my heart")
)
private data class MemoryItem(
    val id: String, val cat: String, val title: String, val date: String,
    val note: String, val fileId: String?, val filename: String?, val mimeType: String?
)

class MainActivity : ComponentActivity() {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(4, 14, 37)
        window.navigationBarColor = android.graphics.Color.rgb(3, 9, 27)
        setContent { UniverseApp() }
    }

    @Composable
    private fun UniverseApp() {
        val scope = rememberCoroutineScope()
        var token by remember { mutableStateOf<String?>(null) }
        var hasEntered by remember { mutableStateOf(false) }
        var displayName by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var role by remember { mutableStateOf("") }
        var screen by remember { mutableStateOf("home") }
        var selected by remember { mutableStateOf<CollectionInfo?>(null) }
        var memories by remember { mutableStateOf<List<MemoryItem>>(emptyList()) }
        var memoriesLoaded by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("Your memories, together in one place.") }
        var busy by remember { mutableStateOf(false) }
        var editorOpen by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf<MemoryItem?>(null) }
        var title by remember { mutableStateOf("") }
        var date by remember { mutableStateOf(java.time.LocalDate.now().toString()) }
        var note by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("photos") }
        var pickedFile by remember { mutableStateOf<Uri?>(null) }
        var pickedName by remember { mutableStateOf("") }
        var activeMemory by remember { mutableStateOf<MemoryItem?>(null) }
        var showExitDialog by remember { mutableStateOf(false) }

        // Always consume the system Back action so Android never closes the
        // Activity while the user is inside the app. Pop the most local UI first.
        BackHandler(enabled = true) {
            when {
                editorOpen -> editorOpen = false
                activeMemory != null -> activeMemory = null
                screen != "home" -> { screen = "home"; selected = null }
                showExitDialog -> showExitDialog = false
                else -> showExitDialog = true
            }
        }

        suspend fun loadMemories() {
            val t = token ?: return
            busy = true
            status = "Loading your memories from Google Drive…"
            try {
                val result = apiGet("/api/memories", t)
                val array = result.optJSONArray("memories")
                val loaded = mutableListOf<MemoryItem>()
                if (array != null) for (i in 0 until array.length()) {
                    val o = array.optJSONObject(i) ?: continue
                    loaded += MemoryItem(
                        o.optString("id"), o.optString("cat"), o.optString("title"),
                        o.optString("date"), o.optString("note"),
                        o.optString("fileId").takeIf { it.isNotBlank() && it != "null" },
                        o.optString("filename").takeIf { it.isNotBlank() && it != "null" },
                        o.optString("mimeType").takeIf { it.isNotBlank() && it != "null" }
                    )
                }
                memories = loaded
                memoriesLoaded = true
                status = if (result.has("error")) "Drive needs to be connected by the admin." else "Private Google Drive · ${loaded.size} memories"
            } catch (e: Exception) {
                memoriesLoaded = false
                status = e.message ?: "Could not load memories."
            } finally { busy = false }
        }

        val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            pickedFile = uri
            pickedName = uri?.let { queryName(contentResolver, it) } ?: ""
        }

        fun signIn() {
            scope.launch {
                busy = true
                status = "Connecting securely to Google…"
                try {
                    val manager = CredentialManager.create(this@MainActivity)
                    val option = GetGoogleIdOption.Builder()
                        .setServerClientId(WEB_CLIENT_ID)
                        .setFilterByAuthorizedAccounts(false)
                        .setAutoSelectEnabled(false)
                        .build()
                    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                    // If no previously available credential is returned, explicitly launch
                    // Google's sign-in flow so the user can choose an account.
                    val response = try {
                        manager.getCredential(this@MainActivity, request)
                    } catch (e: NoCredentialException) {
                        val signInOption = GetSignInWithGoogleOption.Builder(WEB_CLIENT_ID).build()
                        val fallbackRequest = GetCredentialRequest.Builder()
                            .addCredentialOption(signInOption)
                            .build()
                        manager.getCredential(this@MainActivity, fallbackRequest)
                    }
                    val credential = response.credential
                    if (credential !is CustomCredential ||
                        credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                        throw IllegalStateException("Google sign-in did not return an ID token.")
                    }
                    val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleCredential.idToken
                    val me = withContext(Dispatchers.IO) { apiGet("/api/me", idToken) }
                    if (!me.optBoolean("authenticated") || me.optString("role") !in listOf("admin", "member")) {
                        throw IllegalStateException(me.optString("error", "This Google account is not authorized."))
                    }
                    token = idToken
                    displayName = me.optString("name", "Welcome")
                    email = me.optString("email")
                    role = me.optString("role")
                    status = "Welcome, $displayName"
                    loadMemories()
                } catch (e: Exception) {
                    status = e.message ?: "Google sign-in failed."
                } finally { busy = false }
            }
        }

        fun saveMemory() {
            val t = token ?: return
            scope.launch {
                if (editing == null && category in listOf("photos", "songs", "voice", "videos", "files") && pickedFile == null) {
                    status = "Please choose a file for this collection."
                    return@launch
                }
                busy = true
                try {
                    withContext(Dispatchers.IO) {
                        val bodyBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
                            .addFormDataPart("cat", editing?.cat ?: category)
                            .addFormDataPart("title", title)
                            .addFormDataPart("date", date)
                            .addFormDataPart("note", note)
                        if (editing != null) {
                            editing?.fileId?.let { bodyBuilder.addFormDataPart("fileId", it) }
                            editing?.filename?.let { bodyBuilder.addFormDataPart("filename", it) }
                            editing?.mimeType?.let { bodyBuilder.addFormDataPart("mimeType", it) }
                        } else if (pickedFile != null) {
                            val uri = pickedFile!!
                            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IOException("Could not read selected file.")
                            if (bytes.size > 95 * 1024 * 1024) throw IOException("File must be 95 MB or smaller.")
                            val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                            bodyBuilder.addFormDataPart("file", pickedName.ifBlank { "memory-file" },
                                bytes.toRequestBody(mime.toMediaTypeOrNull()))
                        }
                        val req = Request.Builder().url("$API/api/memories")
                            .header("Authorization", "Bearer $t").post(bodyBuilder.build()).build()
                        http.newCall(req).execute().use { response ->
                            val text = response.body?.string().orEmpty()
                            if (!response.isSuccessful) throw IOException(JSONObject(text).optString("error", "Save failed."))
                        }
                    }
                    editorOpen = false
                    pickedFile = null
                    pickedName = ""
                    loadMemories()
                    status = "Memory saved."
                } catch (e: Exception) { status = e.message ?: "Could not save memory." }
                finally { busy = false }
            }
        }

        fun deleteMemory(item: MemoryItem) {
            val t = token ?: return
            scope.launch {
                busy = true
                try {
                    withContext(Dispatchers.IO) {
                        val req = Request.Builder().url("$API/api/memories/${Uri.encode(item.id)}")
                            .header("Authorization", "Bearer $t").delete().build()
                        http.newCall(req).execute().use {
                            if (!it.isSuccessful) throw IOException("Delete failed.")
                        }
                    }
                    loadMemories()
                } catch (e: Exception) { status = e.message ?: "Delete failed." }
                finally { busy = false }
            }
        }

        MaterialTheme(colorScheme = darkColorScheme(
            primary = Rose, secondary = Gold, background = Ink, surface = Plum,
            onPrimary = Ink, onSecondary = Ink, onBackground = Cream, onSurface = Cream
        )) {
            Box(Modifier.fillMaxSize()) {
                if (token != null) {
                    Image(
                        painter = painterResource(id = R.drawable.universe_auth_bg),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(Modifier.fillMaxSize().background(Color(0xB006102B)))
                    FloatingRomanceOverlay()
                }
                if (token == null && !hasEntered) {
                    ReferenceWelcomeScreen(onEnter = { hasEntered = true })
                } else if (token == null) {
                    GoogleAuthScreen(busy = busy, status = status, onSignIn = ::signIn)
                } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("MY LITTLE UNIVERSE", color = Color(0xFFFFD36A), fontSize = 10.sp, letterSpacing = 3.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Cursive)
                            Text("♡", color = Cream, fontSize = 28.sp, fontWeight = FontWeight.Light)
                        }
                        if (token != null) TextButton(onClick = {
                            token = null; memories = emptyList(); role = ""; email = ""; screen = "home"; selected = null
                            status = "Signed out."
                        }) { Text("Sign out", color = Gold) }
                    }
                    when {
                        screen == "home" -> {
                            Spacer(Modifier.height(10.dp))
                            Text("Memories with YOU ♡", color = Color.White, fontSize = 31.sp, fontWeight = FontWeight.Medium, fontFamily = androidx.compose.ui.text.font.FontFamily.Cursive)
                            Text("A little place for everything we treasure.", color = Color(0xFFD5EFFF), fontSize = 14.sp)
                            Spacer(Modifier.height(18.dp))
                            if (role == "admin") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(onClick = {
                                        val t = token ?: return@OutlinedButton
                                        scope.launch {
                                            busy = true
                                            try {
                                                val result = apiGet("/oauth/start", t)
                                                val auth = result.optString("authorization_url")
                                                if (!auth.startsWith("https://accounts.google.com/")) throw IOException("Unexpected Google authorization URL.")
                                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(auth)))
                                                status = "Finish Drive authorization in the browser, then return here."
                                            } catch (e: Exception) { status = e.message ?: "Could not connect Drive." }
                                            finally { busy = false }
                                        }
                                    }, modifier = Modifier.weight(1f)) { Text("Connect Drive") }
                                    OutlinedButton(onClick = {
                                        val t = token ?: return@OutlinedButton
                                        scope.launch {
                                            busy = true
                                            try {
                                                val result = apiGet("/api/drive/status", t)
                                                status = if (result.optBoolean("folder_access")) "Google Drive connected." else "Google Drive is not connected yet."
                                                if (result.optBoolean("folder_access")) loadMemories()
                                            } catch (e: Exception) { status = e.message ?: "Could not check Drive." }
                                            finally { busy = false }
                                        }
                                    }, modifier = Modifier.weight(1f)) { Text("Check Drive") }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            Surface(color = Color(0xD9091B3B), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x6646DFFF))) {
                                Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(displayName, color = Cream, fontWeight = FontWeight.Medium)
                                        Text(if (role == "admin") "Administrator" else "Partner", color = Gold, fontSize = 11.sp)
                                    }
                                    Text("${memories.size} memories", color = Color(0xFFE0B5BD), fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 22.dp)
                            ) {
                                items(collections.size) { index ->
                                    val c = collections[index]
                                    val count = memories.count { it.cat == c.id }
                                    val countLabel = if (memoriesLoaded) "$count items" else if (busy) "Loading memories…" else "Tap to retry"
                                    CollectionCard(c, countLabel) { selected = c; screen = "collection" }
                                }
                            }
                        }
                        else -> {
                            val c = selected ?: collections.first()
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = { screen = "home"; activeMemory = null }) { Text("‹  COLLECTIONS", color = Gold, letterSpacing = 1.sp) }
                                Spacer(Modifier.weight(1f))
                                if (role == "admin") TextButton(onClick = {
                                    editing = null; title = ""; note = ""; date = java.time.LocalDate.now().toString()
                                    category = c.id; pickedFile = null; pickedName = ""; editorOpen = true
                                }) { Text("+ Add", color = Gold) }
                            }
                            Text(c.title, color = Cream, fontSize = 29.sp, fontWeight = FontWeight.Medium)
                            Text(c.subtitle, color = Color(0xFFE0B5BD), fontSize = 13.sp)
                            Spacer(Modifier.height(12.dp))
                            val list = memories.filter { it.cat == c.id }.sortedByDescending { it.date }
                            if (list.isEmpty()) {
                                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                    Text("♡  Every memory has a home here.", color = Color(0xFFD4AAB5))
                                }
                            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom=22.dp)) {
                                items(list, key = { it.id }) { item ->
                                    MemoryCard(item, role == "admin", token ?: "", list.filter { it.mimeType.orEmpty().startsWith("image/") || it.filename.orEmpty().lowercase().let { n -> n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".gif") || n.endsWith(".bmp") } }, onEdit = {
                                        editing = item; title = item.title; date = item.date; note = item.note
                                        category = item.cat; pickedFile = null; pickedName = ""; editorOpen = true
                                    }, onDelete = { deleteMemory(item) }, onOpen = { activeMemory = item })
                                }
                            }
                        }
                    }
                    if (token != null && busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom=4.dp), color = Rose)
                    if (token != null) Text(status, color = Color(0xFFB98F9E), fontSize = 10.sp, modifier = Modifier.padding(bottom=8.dp))
                }
                }
            }

            if (showExitDialog) AlertDialog(
                onDismissRequest = { showExitDialog = false },
                title = { Text("Exit My Little Universe?") },
                text = { Text("Do you want to close the app?") },
                confirmButton = {
                    TextButton(onClick = { showExitDialog = false; finish() }) {
                        Text("Exit", color = Gold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showExitDialog = false }) {
                        Text("Stay", color = Gold)
                    }
                }
            )

            if (editorOpen) AlertDialog(
                onDismissRequest = { editorOpen = false },
                title = { Text(if (editing == null) "Add a memory" else "Edit memory") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (editing == null) {
                            Text("Collection: ${collections.first { it.id == category }.title}", color = Gold, fontSize = 12.sp)
                            OutlinedButton(onClick = {
                                val types = when(category) {
                                    "photos" -> arrayOf("image/*")
                                    "songs", "voice" -> arrayOf("audio/*")
                                    "videos" -> arrayOf("video/*")
                                    else -> arrayOf("*/*")
                                }
                                filePicker.launch(types)
                            }) { Text(if (pickedName.isBlank()) "Choose file (optional)" else pickedName, maxLines=1, overflow=TextOverflow.Ellipsis) }
                        }
                        OutlinedTextField(title, { title = it }, label = { Text("Memory title") }, singleLine = true)
                        OutlinedTextField(date, { date = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true)
                        OutlinedTextField(note, { note = it }, label = { Text("Your message") }, minLines = 2)
                    }
                },
                confirmButton = { TextButton(onClick = ::saveMemory, enabled = !busy && title.isNotBlank() && date.isNotBlank()) { Text("Save", color = Gold) } },
                dismissButton = { TextButton(onClick = { editorOpen = false }) { Text("Cancel") } }
            )
            activeMemory?.let { item ->
                AlertDialog(
                    onDismissRequest = { activeMemory = null },
                    title = { Text(item.title) },
                    text = { Column {
                        Text(item.date, color = Gold, fontSize = 12.sp)
                        if (item.note.isNotBlank()) Text(item.note, modifier = Modifier.padding(top=8.dp))
                        if (item.fileId != null) {
                            Text("Private media file: ${item.filename ?: "attachment"}", color = Color(0xFFE0B5BD), modifier = Modifier.padding(top=12.dp))
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = {
                                val t = token ?: return@Button
                                scope.launch {
                                    busy = true
                                    try {
                                        val local = withContext(Dispatchers.IO) {
                                            val req = Request.Builder().url(API + "/api/file/" + Uri.encode(item.fileId))
                                                .header("Authorization", "Bearer " + t).get().build()
                                            http.newCall(req).execute().use { response ->
                                                if (!response.isSuccessful) throw IOException("Could not download this private file.")
                                                val safe = (item.filename ?: ("memory-" + item.id)).replace(Regex("[^A-Za-z0-9._-]"), "_")
                                                val out = File(cacheDir, "memory_" + item.id + "_" + safe)
                                                response.body?.byteStream()?.use { input -> out.outputStream().use { input.copyTo(it) } }
                                                    ?: throw IOException("Empty file response.")
                                                out
                                            }
                                        }
                                        val contentUri = FileProvider.getUriForFile(this@MainActivity, packageName + ".files", local)
                                        val mime = item.mimeType?.takeIf { it.contains("/") } ?: "*/*"
                                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(contentUri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                    } catch (e: Exception) { status = e.message ?: "Could not open attachment." }
                                    finally { busy = false }
                                }
                            }, enabled = !busy) { Text(if (busy) "Loading attachment…" else "Open attachment") }
                        }
                    } },
                    confirmButton = { TextButton(onClick = { activeMemory = null }) { Text("Close", color = Gold) } }
                )
            }
        }
    }

    @Composable
    private fun MediaPreview(item: MemoryItem, bearer: String, photoItems: List<MemoryItem>) {
        var localFile by remember(item.fileId) { mutableStateOf<File?>(null) }
        var loading by remember(item.fileId) { mutableStateOf(false) }
        var error by remember(item.fileId) { mutableStateOf("") }
        var requested by remember(item.fileId) { mutableStateOf(true) }
        var bitmap by remember(item.fileId) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
        val mime = item.mimeType.orEmpty().lowercase()
        val name = item.filename.orEmpty().lowercase()
        val isImage = mime.startsWith("image/") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp") || name.endsWith(".gif") || name.endsWith(".bmp")
        val isVideo = mime.startsWith("video/") || name.endsWith(".mp4") || name.endsWith(".webm") || name.endsWith(".mov") || name.endsWith(".mkv") || name.endsWith(".3gp")
        val isAudio = mime.startsWith("audio/") || name.endsWith(".mp3") || name.endsWith(".m4a") || name.endsWith(".aac") || name.endsWith(".wav") || name.endsWith(".ogg") || name.endsWith(".opus") || name.endsWith(".flac")
        LaunchedEffect(item.fileId, bearer, requested) {
            val id = item.fileId ?: return@LaunchedEffect
            if (!requested || localFile != null || loading) return@LaunchedEffect
            loading = true
            error = ""
            try {
                localFile = withContext(Dispatchers.IO) {
                    val safeName = (item.filename ?: id).replace(Regex("[^A-Za-z0-9._-]"), "_")
                    val out = File(cacheDir, "preview_" + id + "_" + safeName)
                    // Check cache before making any network request.
                    if (out.exists() && out.length() > 0L) return@withContext out
                    val request = Request.Builder().url("$API/api/file/" + Uri.encode(id)).header("Authorization", "Bearer " + bearer).get().build()
                    http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("Server returned " + response.code + ": " + response.message)
                        val body = response.body ?: throw IOException("The server returned an empty file.")
                        val temp = File(cacheDir, "preview_" + id + "_" + safeName + ".tmp")
                        try {
                            body.byteStream().use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                            if (!temp.exists() || temp.length() == 0L) throw IOException("Downloaded file is empty.")
                            if (out.exists()) out.delete()
                            if (!temp.renameTo(out)) {
                                temp.copyTo(out, overwrite = true)
                                temp.delete()
                            }
                        } catch (e: Exception) {
                            temp.delete()
                            throw e
                        }
                        out
                    }
                }
                if (isImage) {
                    bitmap = withContext(Dispatchers.IO) {
                        BitmapFactory.decodeFile(localFile!!.absolutePath)?.asImageBitmap()
                    }
                    if (bitmap == null) error = "Image format could not be decoded on this device."
                }
            } catch (e: Exception) {
                error = e.message ?: "Could not load this media. Tap retry."
                localFile = null
            } finally { loading = false }
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 10.dp).background(Color(0xFF211321), RoundedCornerShape(12.dp)).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val file = localFile
            when {
                loading -> {
                    CircularProgressIndicator(color = Rose, modifier = Modifier.size(26.dp))
                    Text("Loading your memory…", color = Color(0xFFE0B5BD), fontSize = 11.sp, modifier = Modifier.padding(top=8.dp))
                }
                file == null -> {
                    Text(when { isImage -> "Photo"; isVideo -> "Video"; isAudio -> "Audio"; else -> "Attachment" }, color = Gold, fontSize = 13.sp)
                    if (error.isNotBlank()) {
                        Text(error, color = Color(0xFFFFB4AB), fontSize = 11.sp, modifier = Modifier.padding(top=5.dp))
                        Button(onClick = { requested = false; error = ""; requested = true }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB8758E))) {
                            Text("Retry preview", color = Ink)
                        }
                    } else {
                        CircularProgressIndicator(color = Rose, modifier = Modifier.size(22.dp).padding(top=6.dp))
                        Text("Preparing preview…", color = Color(0xFFE0B5BD), fontSize = 11.sp, modifier = Modifier.padding(top=6.dp))
                    }
                }
                isImage -> {
                    val image = bitmap
                    if (image != null) PhotoPreviewViewer(image, item.date, file, photoItems, bearer)
                    else Text("Image preview unavailable", color=Gold, fontSize=12.sp)
                }
                isVideo -> VideoPreviewPlayer(file)
                isAudio -> AudioPreview(file, item.filename ?: item.title)
                else -> Text("Preview isn't supported for this file type. Use Open attachment.", color=Color(0xFFE0B5BD), fontSize=10.sp)
            }
        }
    }

    @Composable
    private fun PhotoPreviewViewer(image: androidx.compose.ui.graphics.ImageBitmap, date: String, file: File, photoItems: List<MemoryItem>, bearer: String) {
        var opened by remember(file.absolutePath) { mutableStateOf(false) }
        var zoom by remember(file.absolutePath) { mutableFloatStateOf(1f) }
        var photos by remember(file.absolutePath) { mutableStateOf(listOf(image)) }
        var currentIndex by remember(file.absolutePath) { mutableIntStateOf(0) }
        var autoPlay by remember(file.absolutePath) { mutableStateOf(true) }
        var secondsLeft by remember(file.absolutePath) { mutableIntStateOf(5) }
        val accent = Color(0xFFB66CFF)
        val pink = Color(0xFFFF62C9)
        val validPhotos = remember(photoItems) { photoItems.filter { it.fileId != null } }

        LaunchedEffect(file.absolutePath, validPhotos, bearer) {
            val loaded = mutableListOf<androidx.compose.ui.graphics.ImageBitmap>()
            for (item in validPhotos) {
                try {
                    val photoFile = withContext(Dispatchers.IO) {
                        val id = item.fileId ?: return@withContext null
                        val safeName = (item.filename ?: id).replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val out = File(cacheDir, "preview_" + id + "_" + safeName)
                        if (out.exists() && out.length() > 0L) return@withContext out
                        val request = Request.Builder().url("$API/api/file/" + Uri.encode(id)).header("Authorization", "Bearer " + bearer).get().build()
                        http.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) throw IOException("Photo download failed (${response.code}).")
                            val temp = File(cacheDir, "slideshow_" + id + ".tmp")
                            response.body?.byteStream()?.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                                ?: throw IOException("Empty photo response.")
                            if (!temp.exists() || temp.length() == 0L) throw IOException("Empty photo file.")
                            if (out.exists()) out.delete()
                            if (!temp.renameTo(out)) { temp.copyTo(out, overwrite = true); temp.delete() }
                        }
                        out
                    }
                    if (photoFile != null) {
                        val decoded = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(photoFile.absolutePath)?.asImageBitmap() }
                        if (decoded != null) loaded.add(decoded)
                    }
                } catch (_: Exception) { }
            }
            if (loaded.isNotEmpty()) { photos = loaded; currentIndex = 0 }
        }

        LaunchedEffect(opened, autoPlay, currentIndex, photos.size) {
            if (opened && autoPlay && photos.size > 1) {
                secondsLeft = 5
                repeat(5) { delay(1000); secondsLeft = 4 - it }
                currentIndex = (currentIndex + 1) % photos.size
                zoom = 1f
            }
        }
        fun previousPhoto() { if (photos.isNotEmpty()) currentIndex = (currentIndex - 1 + photos.size) % photos.size; zoom = 1f }
        fun nextPhoto() { if (photos.isNotEmpty()) currentIndex = (currentIndex + 1) % photos.size; zoom = 1f }

        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF090610), RoundedCornerShape(15.dp))
            .border(1.2.dp, Brush.linearGradient(listOf(accent, pink, accent)), RoundedCornerShape(15.dp))
            .clickable { opened = true }, contentAlignment = Alignment.Center) {
            Image(image, contentDescription = "Open photo slideshow", modifier = Modifier.fillMaxSize().padding(3.dp), contentScale = ContentScale.Fit)
            Text("⛶", color = Color.White, fontSize = 22.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp))
        }
        if (opened) {
            Dialog(onDismissRequest = { opened = false; zoom = 1f }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF08051A))) {
                    Image(photos.getOrElse(currentIndex) { image }, contentDescription = "Photo ${currentIndex + 1} of ${photos.size}",
                        modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = zoom, scaleY = zoom), contentScale = ContentScale.Fit)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x99060418), Color.Transparent, Color(0xCC05030D)))))
                    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { opened = false; zoom = 1f }) { Text("‹", color = Color.White, fontSize = 34.sp) }
                        Spacer(Modifier.weight(1f))
                        Surface(color = Color(0x99200C3D), shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .7f))) {
                            Text("♡  ${currentIndex + 1} / ${photos.size}", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 17.dp, vertical = 10.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { zoom = (zoom + .25f).coerceAtMost(4f) }) { Text("+", color = Color.White, fontSize = 25.sp) }
                    }
                    if (photos.size > 1) Surface(Modifier.align(Alignment.TopEnd).padding(top = 86.dp, end = 16.dp),
                        color = Color(0xAA190B35), shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, pink.copy(alpha = .65f))) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("◷  Next photo in ", color = Color.White, fontSize = 12.sp)
                            Text("${secondsLeft}s", color = pink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(Modifier.align(Alignment.CenterStart).padding(start = 12.dp), color = Color(0x77080018), shape = CircleShape) {
                        TextButton(onClick = { previousPhoto() }) { Text("‹", color = Color.White, fontSize = 34.sp) }
                    }
                    Surface(Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), color = Color(0x77080018), shape = CircleShape) {
                        TextButton(onClick = { nextPhoto() }) { Text("›", color = Color.White, fontSize = 34.sp) }
                    }
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE07030F))))
                        .padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Our Little Universe", color = Color.White, fontSize = 19.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Cursive)
                            Spacer(Modifier.weight(1f)); Text("♡", color = pink, fontSize = 25.sp)
                        }
                        Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .22f), RoundedCornerShape(4.dp))) {
                            Box(Modifier.fillMaxWidth((currentIndex + 1).toFloat() / photos.size.coerceAtLeast(1)).fillMaxHeight()
                                .background(Brush.horizontalGradient(listOf(pink, accent)), RoundedCornerShape(4.dp)))
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { autoPlay = !autoPlay; secondsLeft = 5 }) {
                                Text(if (autoPlay) "Ⅱ  PAUSE" else "▶  AUTO PLAY", color = Color.White, fontSize = 12.sp, letterSpacing = 1.sp)
                            }
                            Surface(color = Color(0x99210B45), shape = RoundedCornerShape(30.dp), border = androidx.compose.foundation.BorderStroke(1.3.dp, pink)) {
                                TextButton(onClick = { autoPlay = !autoPlay; secondsLeft = 5 }) {
                                    Text(if (autoPlay) "Ⅱ  Auto Play" else "▶  Auto Play", color = Color.White, fontSize = 13.sp)
                                }
                            }
                            TextButton(onClick = { zoom = 1f }) { Text("RESET", color = Color.White, fontSize = 11.sp) }
                        }
                    }
                }
            }
        }
    }

        @Composable
    private fun VideoPreviewPlayer(file: File) {
        var fullScreen by remember(file.absolutePath) { mutableStateOf(false) }
        var inlineVideoView by remember(file.absolutePath) { mutableStateOf<VideoView?>(null) }
        var fullScreenVideoView by remember(file.absolutePath) { mutableStateOf<VideoView?>(null) }
        val activeVideoView = if (fullScreen) fullScreenVideoView ?: inlineVideoView else inlineVideoView
        var prepared by remember(file.absolutePath) { mutableStateOf(false) }
        var playing by remember(file.absolutePath) { mutableStateOf(false) }
        var controlsVisible by remember(file.absolutePath) { mutableStateOf(true) }
        var duration by remember(file.absolutePath) { mutableIntStateOf(0) }
        var position by remember(file.absolutePath) { mutableIntStateOf(0) }
        val accent = Color(0xFFB66CFF)
        val accentGlow = Color(0xFFD6A4FF)

        DisposableEffect(file.absolutePath) {
            onDispose {
                try { inlineVideoView?.stopPlayback(); fullScreenVideoView?.stopPlayback() }
                catch (_: Exception) {}
            }
        }
        LaunchedEffect(prepared, playing, fullScreen) {
            while (prepared && playing) {
                try { position = activeVideoView?.currentPosition ?: position }
                catch (_: Exception) {}
                delay(250)
            }
        }
        LaunchedEffect(playing, controlsVisible) {
            if (playing && controlsVisible) {
                delay(1400)
                controlsVisible = false
            }
        }
        LaunchedEffect(fullScreen) {
            if (!fullScreen && prepared) {
                delay(250)
                try {
                    inlineVideoView?.seekTo(position)
                    if (playing) inlineVideoView?.start()
                } catch (_: Exception) {}
            }
        }
        fun clock(ms: Int): String {
            val seconds = (ms / 1000).coerceAtLeast(0)
            return "%02d:%02d".format(seconds / 60, seconds % 60)
        }
        fun toggleFullScreen() {
            if (fullScreen) {
                position = fullScreenVideoView?.currentPosition ?: position
                try { fullScreenVideoView?.pause() } catch (_: Exception) {}
                fullScreen = false
            } else {
                position = inlineVideoView?.currentPosition ?: position
                try { inlineVideoView?.pause() } catch (_: Exception) {}
                fullScreen = true
            }
            controlsVisible = true
        }
        @Composable
        fun PlayerSurface(expanded: Boolean) {
            Box(
                Modifier.fillMaxWidth()
                    .then(if (expanded) Modifier.fillMaxHeight() else Modifier.aspectRatio(16f / 9f))
                    .background(Color.Black, RoundedCornerShape(if (expanded) 0.dp else 16.dp))
                    .clip(RoundedCornerShape(if (expanded) 0.dp else 16.dp))
            ) {
                AndroidView(
                    factory = { context ->
                        VideoView(context).apply {
                            setVideoPath(file.absolutePath)
                            setOnPreparedListener { media ->
                                media.isLooping = false
                                duration = media.duration.coerceAtLeast(0)
                                if (expanded) {
                                    media.seekTo(position.coerceIn(0, duration))
                                    if (playing) media.start()
                                }
                                prepared = true
                            }
                            setOnCompletionListener { playing = false; position = duration; controlsVisible = true }
                            setOnTouchListener { _, event ->
                                if (event.action == android.view.MotionEvent.ACTION_DOWN) controlsVisible = true
                                false
                            }
                            if (expanded) fullScreenVideoView = this else inlineVideoView = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // VideoView can consume taps; this transparent layer restores controls.
                if (prepared && !controlsVisible) {
                    Box(
                        Modifier.fillMaxSize().clickable(
                            indication = null,
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        ) { controlsVisible = true }
                    )
                }

                if (prepared && controlsVisible) {
                    // Cinematic top bar.
                    Row(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
                            .then(if (expanded) Modifier.statusBarsPadding() else Modifier)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (expanded) {
                            TextButton(onClick = { toggleFullScreen() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text("‹", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Light)
                            }
                        } else {
                            Text("▶", color = Color.White.copy(alpha = .8f), fontSize = 15.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { toggleFullScreen() }, contentPadding = PaddingValues(8.dp)) {
                            Text(if (expanded) "⤢" else "⛶", color = Color.White, fontSize = 25.sp)
                        }
                    }

                    // Large central transport controls.
                    Row(
                        Modifier.align(Alignment.Center).fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                val next = ((activeVideoView?.currentPosition ?: position) - 10000).coerceAtLeast(0)
                                position = next
                                try { activeVideoView?.seekTo(next) } catch (_: Exception) {}
                            },
                            contentPadding = PaddingValues(12.dp)
                        ) { Text("↶\n10", color = Color.White, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 17.sp) }

                        Spacer(Modifier.width(18.dp))
                        Button(
                            onClick = {
                                try {
                                    val view = activeVideoView
                                    if (view != null) {
                                        if (view.isPlaying) { view.pause(); playing = false }
                                        else {
                                            if (position >= duration && duration > 0) view.seekTo(0)
                                            view.start(); playing = true
                                        }
                                        controlsVisible = true
                                    }
                                } catch (_: Exception) {}
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.size(if (expanded) 76.dp else 60.dp)
                                .border(1.5.dp, accentGlow.copy(alpha = .85f), CircleShape),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0x55000000))
                        ) {
                            Text(if (playing) "Ⅱ" else "▶", color = Color.White, fontSize = 27.sp)
                        }
                        Spacer(Modifier.width(18.dp))
                        TextButton(
                            onClick = {
                                val next = ((activeVideoView?.currentPosition ?: position) + 10000).coerceAtMost(duration)
                                position = next
                                try { activeVideoView?.seekTo(next) } catch (_: Exception) {}
                            },
                            contentPadding = PaddingValues(12.dp)
                        ) { Text("10\n↷", color = Color.White, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 17.sp) }
                    }

                    // Bottom gradient and timeline, kept above Android navigation controls.
                    Column(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                            .then(if (expanded) Modifier.navigationBarsPadding() else Modifier)
                            .padding(horizontal = if (expanded) 20.dp else 10.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(clock(position), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Slider(
                                value = position.toFloat().coerceIn(0f, duration.coerceAtLeast(1).toFloat()),
                                onValueChange = {
                                    position = it.toInt()
                                    try { activeVideoView?.seekTo(position) } catch (_: Exception) {}
                                },
                                valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                                modifier = Modifier.weight(1f).height(30.dp).padding(horizontal = 8.dp),
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = accent,
                                    inactiveTrackColor = Color(0x99FFFFFF)
                                )
                            )
                            Text(clock(duration), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("▶", color = Color.White.copy(alpha = .85f), fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(if (playing) "Playing" else "Paused", color = Color.White.copy(alpha = .8f), fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { toggleFullScreen() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Text(if (expanded) "EXIT FULL SCREEN  ⤢" else "FULL SCREEN  ⛶", color = Color.White, fontSize = 10.sp, letterSpacing = 1.sp)
                            }
                        }
                    }
                } else if (!prepared) {
                    CircularProgressIndicator(color = accentGlow, modifier = Modifier.align(Alignment.Center).size(30.dp))
                }
            }
        }

        PlayerSurface(false)
        if (fullScreen) {
            Dialog(
                onDismissRequest = { toggleFullScreen() },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    PlayerSurface(true)
                }
            }
        }
    }

    @Composable
    private fun AudioPreview(file: File, displayName: String) {
        var player by remember(file.absolutePath) { mutableStateOf<android.media.MediaPlayer?>(null) }
        var prepared by remember(file.absolutePath) { mutableStateOf(false) }
        var playing by remember(file.absolutePath) { mutableStateOf(false) }
        var position by remember(file.absolutePath) { mutableIntStateOf(0) }
        var duration by remember(file.absolutePath) { mutableIntStateOf(0) }
        var error by remember(file.absolutePath) { mutableStateOf("") }
        val gold = Color(0xFFFFC83D)
        val softGold = Color(0xFFFFE5A3)
        val trackName = displayName.substringBeforeLast('.', displayName)
        val coupleArt = remember {
            try {
                val bytes = java.util.Base64.getDecoder().decode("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")
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) { null }
        }
        DisposableEffect(file.absolutePath) {
            val mediaPlayer = android.media.MediaPlayer()
            player = mediaPlayer
            try {
                mediaPlayer.setDataSource(file.absolutePath)
                mediaPlayer.setOnPreparedListener { duration = it.duration.coerceAtLeast(0); prepared = true }
                mediaPlayer.setOnCompletionListener { playing = false; position = duration }
                mediaPlayer.setOnErrorListener { _, _, _ ->
                    error = "Audio playback failed. This format may not be supported."
                    playing = false
                    true
                }
                mediaPlayer.prepareAsync()
            } catch (e: Exception) { error = e.message ?: "Audio playback failed." }
            onDispose {
                try { mediaPlayer.release() } catch (_: Exception) {}
                player = null
            }
        }
        LaunchedEffect(prepared, playing) {
            while (prepared && playing) {
                try { position = player?.currentPosition?.coerceIn(0, duration.coerceAtLeast(0)) ?: position } catch (_: Exception) {}
                delay(350)
            }
        }
        fun timeLabel(ms: Int): String {
            val total = (ms / 1000).coerceAtLeast(0)
            return "%d:%02d".format(total / 60, total % 60)
        }
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFF241018), Color(0xFF0B0910), Color(0xFF241018))), RoundedCornerShape(24.dp))
                .border(1.5.dp, gold, RoundedCornerShape(24.dp))
                .padding(horizontal=10.dp, vertical=10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                Box(
                    Modifier.size(82.dp).background(Color(0xFF24131D), RoundedCornerShape(15.dp)).border(1.dp, gold.copy(alpha=.8f), RoundedCornerShape(15.dp)),
                    contentAlignment=Alignment.Center
                ) {
                    if (coupleArt != null) {
                        Image(coupleArt, contentDescription="Romantic couple album artwork", modifier=Modifier.fillMaxSize().padding(2.dp), contentScale=ContentScale.Crop)
                    } else {
                        Text("♡", color=gold, fontSize=34.sp)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                        Text(trackName, color=Color(0xFFFFF5E8), fontSize=13.sp, fontWeight=FontWeight.Bold, maxLines=1, overflow=TextOverflow.Ellipsis, modifier=Modifier.weight(1f))
                        Text("♡", color=Color.White, fontSize=20.sp)
                    }
                    Text("A little memory...", color=Color(0xFFE6B8E8), fontSize=10.sp, maxLines=1, overflow=TextOverflow.Ellipsis)
                    Slider(
                        value=if (duration>0) position.toFloat().coerceIn(0f,duration.toFloat()) else 0f,
                        onValueChange={ value -> position=value.toInt(); if (prepared) try { player?.seekTo(position) } catch (_:Exception) {} },
                        valueRange=0f..duration.coerceAtLeast(1).toFloat(),
                        enabled=prepared,
                        modifier=Modifier.fillMaxWidth().height(25.dp),
                        colors=SliderDefaults.colors(thumbColor=gold, activeTrackColor=gold, inactiveTrackColor=Color(0xFF66515B))
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                        Text(timeLabel(position), color=Color.White, fontSize=10.sp)
                        Spacer(Modifier.weight(1f))
                        Text(timeLabel(duration), color=Color.White, fontSize=10.sp)
                        Text("  ◖))", color=Color.White, fontSize=15.sp)
                    }
                }
                Button(
                    enabled=prepared && error.isBlank(),
                    onClick={
                        val p=player ?: return@Button
                        try {
                            if (playing) { p.pause(); playing=false }
                            else { if (position>=duration && duration>0) p.seekTo(0); p.start(); playing=true }
                        } catch (_:Exception) { error="Unable to control audio playback." }
                    },
                    shape=CircleShape,
                    contentPadding=PaddingValues(0.dp),
                    modifier=Modifier.size(49.dp),
                    colors=ButtonDefaults.buttonColors(containerColor=gold, disabledContainerColor=gold.copy(alpha=.4f))
                ) { Text(if (playing) "Ⅱ" else "▶", color=Color(0xFF211321), fontSize=19.sp) }
            }
            Box(Modifier.fillMaxWidth().height(8.dp)) {
                Box(Modifier.fillMaxWidth().height(2.dp).align(Alignment.Center).background(Brush.horizontalGradient(listOf(Color.Transparent, gold.copy(alpha=.9f), Color.Transparent))))
            }
            if (!prepared && error.isBlank()) Text("Preparing audio…", color=softGold, fontSize=9.sp, modifier=Modifier.align(Alignment.CenterHorizontally))
            if (error.isNotBlank()) Text(error, color=Color(0xFFFFB4AB), fontSize=10.sp)
        }
    }

    @Composable
    private fun CollectionCard(c: CollectionInfo, countLabel: String, onClick: () -> Unit) {
        val accent = when (c.id) {
            "photos" -> Color(0xFF62DFFF)
            "songs" -> Color(0xFFB78BFF)
            "videos" -> Color(0xFFFF82D6)
            "voice" -> Color(0xFFFFD36A)
            "letters" -> Color(0xFFFF91B9)
            else -> Color(0xFF8FE8D0)
        }
        Surface(
            color = Color(0xD90A1740),
            shape = RoundedCornerShape(22.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .68f)),
            modifier = Modifier.fillMaxWidth().height(174.dp).clickable(onClick = onClick),
            shadowElevation = 8.dp
        ) {
            Box(Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(accent.copy(alpha = .16f), Color(0x331B2C68), Color(0x22100932)))
            ).padding(12.dp)) {
                Text("↗", color = accent, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd))
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        color = accent.copy(alpha = .16f),
                        shape = RoundedCornerShape(17.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .55f)),
                        modifier = Modifier.size(58.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(c.icon, color = accent, fontSize = 29.sp)
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                    Text(
                        c.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Cursive,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        c.subtitle,
                        color = Color(0xFFD4E8FA),
                        fontSize = 10.sp,
                        maxLines = 2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(countLabel, color = if (countLabel.startsWith("Loading")) Color(0xFFB8DFFF) else Color(0xFFFFD36A), fontSize = 10.sp)
                }
            }
        }
    }

    @Composable
    private fun MemoryCard(item: MemoryItem, admin: Boolean, bearer: String, photoItems: List<MemoryItem>, onEdit: () -> Unit, onDelete: () -> Unit, onOpen: () -> Unit) {
        Surface(color = Color(0xFF63354D).copy(alpha=.62f), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.date, color = Gold, fontSize = 10.sp, letterSpacing = 1.sp)
                if (item.fileId == null) {
                    Text(item.title, color = Cream, fontSize = 19.sp, fontWeight = FontWeight.Medium, modifier = Modifier.fillMaxWidth().padding(top=5.dp))
                }
                if (item.note.isNotBlank()) Text(item.note, color = Color(0xFFE0B5BD), fontSize = 13.sp, maxLines=3, overflow=TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top=5.dp))
                if (item.fileId != null) { MediaPreview(item, bearer, photoItems) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick=onOpen) { Text("View details", color = Gold) }
                    Spacer(Modifier.weight(1f))
                    Text("Read-only memory", color = Color(0xFFD4AAB5), fontSize = 10.sp)
                }
            }
        }
    }

    private suspend fun apiGet(path: String, bearer: String): JSONObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(API + path).header("Authorization", "Bearer $bearer").get().build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException(JSONObject(body).optString("error", "Request failed (${response.code})."))
            JSONObject(body)
        }
    }

    private fun queryName(resolver: ContentResolver, uri: Uri): String {
        return resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else "selected-file"
        } ?: "selected-file"
    }
}


@Composable
private fun WelcomeScreen(onEnter: () -> Unit) {
    val motion = rememberInfiniteTransition(label = "splash-hearts")
    val pulse by motion.animateFloat(.78f,1.08f,infiniteRepeatable(tween(1800),RepeatMode.Reverse),label="pulse")
    val drift by motion.animateFloat(-14f,14f,infiniteRepeatable(tween(3200),RepeatMode.Reverse),label="drift")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF090522),Color(0xFF25065B),Color(0xFF7A1B9B),Color(0xFF16062D))))) {
        Box(Modifier.align(Alignment.TopStart).offset((-70).dp,70.dp).size(230.dp).graphicsLayer { alpha=.20f*pulse }.background(Color(0xFFFF35C8),CircleShape))
        Box(Modifier.align(Alignment.BottomEnd).offset(75.dp,35.dp).size(250.dp).graphicsLayer { alpha=.18f*pulse }.background(Color(0xFF743BFF),CircleShape))
        listOf("♡","♥","♡","♥","♡","✦").forEachIndexed { i,h ->
            Text(h,color=if(i%2==0) Color(0xFFFF55D8) else Color(0xFFFFC65C),fontSize=(20+i%3*7).sp,
                modifier=Modifier.align(when(i%4){0->Alignment.TopStart;1->Alignment.TopEnd;2->Alignment.CenterStart;else->Alignment.CenterEnd})
                    .offset(x=(if(i%2==0)28 else -28).dp,y=(i*54).dp).graphicsLayer { translationY=drift*(if(i%2==0)1f else -1f) })
        }
        Column(Modifier.fillMaxSize().padding(horizontal=28.dp,vertical=36.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            Text("♡",color=Color(0xFFFF55D8),fontSize=82.sp,modifier=Modifier.graphicsLayer { scaleX=pulse;scaleY=pulse })
            Text("My Little",color=Color.White,fontSize=42.sp,fontWeight=FontWeight.Light)
            Text("Universe",color=Color(0xFFFFC34D),fontSize=49.sp,fontWeight=FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Memories  •  Forever",color=Color(0xFFFFDDF5),fontSize=15.sp,letterSpacing=1.5.sp)
            Spacer(Modifier.height(34.dp))
            Text("☾",color=Color(0xFFFFD9A0),fontSize=96.sp,modifier=Modifier.graphicsLayer { translationY=drift })
            Text("A little world, made of us",color=Color(0xFFF5D7F2),fontSize=15.sp)
            Spacer(Modifier.height(54.dp))
            Button(onClick=onEnter,modifier=Modifier.fillMaxWidth().height(58.dp),shape=RoundedCornerShape(30.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFFFD36A),contentColor=Color(0xFF230B35))) {
                Text("ENTER MY UNIVERSE  ♡",fontSize=14.sp,letterSpacing=1.2.sp,fontWeight=FontWeight.Bold)
            }
            Spacer(Modifier.height(16.dp))
            Text("YOUR MEMORIES • YOUR LITTLE UNIVERSE",color=Color(0xFFE8B8E8),fontSize=9.sp,letterSpacing=1.6.sp)
        }
    }
}


@Composable
private fun FloatingRomanceOverlay() {
    val symbols = listOf("♡", "♥", "✦", "♡", "✧", "♥")
    val colors = listOf(
        Color(0xFFFF8BD8), Color(0xFFFF6FAF), Color(0xFF7DEBFF),
        Color(0xFFFFC978), Color(0xFFB9A0FF), Color(0xFFFF9CCB)
    )
    Box(Modifier.fillMaxSize()) {
        symbols.forEachIndexed { index, symbol ->
            val transition = rememberInfiniteTransition(label = "romance-float-$index")
            val travel by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 6200 + index * 430,
                        delayMillis = index * 520,
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Restart
                ),
                label = "romance-rise-$index"
            )
            val alpha = (0.16f + 0.24f * kotlin.math.abs(kotlin.math.sin(travel * Math.PI))).toFloat()
            Text(
                text = symbol,
                color = colors[index].copy(alpha = alpha),
                fontSize = (17 + index % 3 * 5).sp,
                modifier = Modifier
                    .align(if (index % 2 == 0) Alignment.BottomStart else Alignment.BottomEnd)
                    .offset(
                        x = (18 + index * 29).dp,
                        y = (-((travel * 620f).toInt())).dp
                    )
                    .graphicsLayer {
                        rotationZ = (travel * if (index % 2 == 0) 24f else -24f)
                        scaleX = 0.85f + travel * 0.25f
                        scaleY = 0.85f + travel * 0.25f
                    }
            )
        }
    }
}

@Composable
private fun GoogleAuthScreen(busy:Boolean,status:String,onSignIn:()->Unit) {
    val motion=rememberInfiniteTransition(label="auth-hearts")
    val pulse by motion.animateFloat(.92f,1.06f,infiniteRepeatable(tween(2100),RepeatMode.Reverse),label="auth-pulse")
    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = R.drawable.universe_auth_bg),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            Modifier.fillMaxSize().background(Color(0x66030B20))
        )
        FloatingRomanceOverlay()
        Column(Modifier.fillMaxSize().padding(horizontal=24.dp,vertical=30.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
            Text("♡",color=Color(0xFF72E8FF),fontSize=58.sp)
            Text("My Little",color=Color.White,fontSize=36.sp,fontWeight=FontWeight.Light, fontFamily=androidx.compose.ui.text.font.FontFamily.Cursive)
            Text("Universe",color=Color(0xFFFFD36A),fontSize=44.sp,fontWeight=FontWeight.Bold, fontFamily=androidx.compose.ui.text.font.FontFamily.Cursive)
            Text("Memories  •  Forever",color=Color(0xFFFFDDF5),fontSize=13.sp,letterSpacing=1.3.sp)
            Spacer(Modifier.height(38.dp))
            Surface(color=Color(0xFF19083F).copy(alpha=.88f),shape=RoundedCornerShape(28.dp),border=androidx.compose.foundation.BorderStroke(1.5.dp,Color(0xFFE44BFF)),modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal=22.dp,vertical=28.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("Welcome Back!",color=Color.White,fontSize=32.sp,fontWeight=FontWeight.Light)
                    Spacer(Modifier.height(8.dp))
                    Text("Sign in with your Google Account\nto continue",color=Color(0xFFEAD8F7),fontSize=15.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center,lineHeight=22.sp)
                    Spacer(Modifier.height(26.dp))
                    Button(onClick=onSignIn,enabled=!busy,modifier=Modifier.fillMaxWidth().height(58.dp),shape=RoundedCornerShape(30.dp),colors=ButtonDefaults.buttonColors(containerColor=Color.White,contentColor=Color(0xFF25113C))) {
                        Text("G",color=Color(0xFF4285F4),fontSize=23.sp,fontWeight=FontWeight.Bold)
                        Spacer(Modifier.width(12.dp))
                        Text(if(busy)"Connecting securely…" else "Continue with Google",fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                        AuthFeature("♙","Private"); AuthFeature("☁","Drive Sync"); AuthFeature("♡","Forever")
                    }
                    if(status.isNotBlank()) { Spacer(Modifier.height(18.dp)); Text(status,color=Color(0xFFFFD7E9),fontSize=12.sp,textAlign=androidx.compose.ui.text.style.TextAlign.Center) }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Your memories stay private and protected.",color=Color(0xFFDAB9E8),fontSize=11.sp)
        }
    }
}

@Composable
private fun AuthFeature(icon:String,label:String) {
    Column(horizontalAlignment=Alignment.CenterHorizontally) {
        Text(icon,color=Color(0xFFFFC65C),fontSize=25.sp)
        Text(label,color=Color(0xFFEAD8F7),fontSize=10.sp)
    }
}
