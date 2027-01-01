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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
        window.statusBarColor = android.graphics.Color.rgb(48, 19, 34)
        window.navigationBarColor = android.graphics.Color.rgb(25, 13, 23)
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
                status = if (result.has("error")) "Drive needs to be connected by the admin." else "Private Google Drive · ${loaded.size} memories"
            } catch (e: Exception) {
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
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF54283E), Plum, Ink)))) {
                if (token == null && !hasEntered) {
                    WelcomeScreen(onEnter = { hasEntered = true })
                } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("MY LITTLE UNIVERSE", color = Gold, fontSize = 10.sp, letterSpacing = 3.sp)
                            Text("♡", color = Cream, fontSize = 28.sp, fontWeight = FontWeight.Light)
                        }
                        if (token != null) TextButton(onClick = {
                            token = null; memories = emptyList(); role = ""; email = ""; screen = "home"; selected = null
                            status = "Signed out."
                        }) { Text("Sign out", color = Gold) }
                    }
                    when {
                        token == null -> {
                            Spacer(Modifier.height(70.dp))
                            Text("A universe of", color = Cream, fontSize = 22.sp)
                            Text("little memories.", color = Cream, fontSize = 38.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(16.dp))
                            Text("Every photograph, every melody, every little moment — kept together.", color = Color(0xFFE0B5BD), fontSize = 15.sp, lineHeight = 23.sp)
                            Spacer(Modifier.height(32.dp))
                            Surface(shape = RoundedCornerShape(22.dp), color = Color(0xFF63354D).copy(alpha=.65f), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(22.dp)) {
                                    Text("Your memories stay yours.", color = Cream, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.height(8.dp))
                                    Text("Sign in with an authorized Google account to open your private collection.", color = Color(0xFFE0B5BD), fontSize = 13.sp)
                                    Spacer(Modifier.height(20.dp))
                                    Button(onClick = ::signIn, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                        Text(if (busy) "Please wait…" else "Continue with Google", modifier = Modifier.padding(vertical=7.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            Text(status, color = Color(0xFFD4AAB5), fontSize = 12.sp)
                        }
                        screen == "home" -> {
                            Spacer(Modifier.height(10.dp))
                            Text("Memories with YOU ♡", color = Cream, fontSize = 31.sp, fontWeight = FontWeight.Medium)
                            Text("A little place for everything we treasure.", color = Color(0xFFE0B5BD), fontSize = 14.sp)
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
                            Surface(color = Color(0xFF2A1826).copy(alpha=.8f), shape = RoundedCornerShape(12.dp)) {
                                Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(displayName, color = Cream, fontWeight = FontWeight.Medium)
                                        Text(if (role == "admin") "Administrator" else "Partner", color = Gold, fontSize = 11.sp)
                                    }
                                    Text("${memories.size} memories", color = Color(0xFFE0B5BD), fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom=22.dp)) {
                                items(collections) { c ->
                                    val count = memories.count { it.cat == c.id }
                                    CollectionCard(c, count) { selected = c; screen = "collection" }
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
                                    MemoryCard(item, role == "admin", token ?: "", onEdit = {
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
    private fun MediaPreview(item: MemoryItem, bearer: String) {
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
                    val request = Request.Builder().url("$API/api/file/" + Uri.encode(id)).header("Authorization", "Bearer " + bearer).get().build()
                    http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("Server returned " + response.code + ": " + response.message)
                        val body = response.body ?: throw IOException("The server returned an empty file.")
                        val safeName = (item.filename ?: id).replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val out = File(cacheDir, "preview_" + id + "_" + safeName)
                        body.byteStream().use { input -> out.outputStream().use { output -> input.copyTo(output) } }
                        if (!out.exists() || out.length() == 0L) throw IOException("Downloaded file is empty.")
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
                    Text("Loading " + (item.filename ?: "media") + "…", color = Color(0xFFE0B5BD), fontSize = 11.sp, modifier = Modifier.padding(top=8.dp))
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
                    if (image != null) Image(image, contentDescription = item.title, modifier = Modifier.fillMaxWidth().heightIn(max=280.dp), contentScale=ContentScale.Fit)
                    else Text("Image preview unavailable", color=Gold)
                }
                isVideo -> AndroidView(factory = { context ->
                    VideoView(context).apply {
                        val controller = MediaController(context)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoPath(file.absolutePath)
                        setOnPreparedListener { player ->
                            player.isLooping = false
                            controller.show(5000)
                        }
                    }
                }, modifier = Modifier.fillMaxWidth().height(230.dp))
                isAudio -> AudioPreview(file)
                else -> Text("Preview isn't supported for this file type. Use Open attachment.", color=Color(0xFFE0B5BD), fontSize=12.sp)
            }
        }
    }

    @Composable
    private fun AudioPreview(file: File) {
        var player by remember(file.absolutePath) { mutableStateOf<android.media.MediaPlayer?>(null) }
        var prepared by remember(file.absolutePath) { mutableStateOf(false) }
        var playing by remember(file.absolutePath) { mutableStateOf(false) }
        var position by remember(file.absolutePath) { mutableIntStateOf(0) }
        var duration by remember(file.absolutePath) { mutableIntStateOf(0) }
        var volume by remember(file.absolutePath) { mutableFloatStateOf(0.82f) }
        var error by remember(file.absolutePath) { mutableStateOf("") }
        val artworkIndex = remember(file.absolutePath) { (file.name.hashCode().toLong().ushr(1) % 5).toInt() }
        val artworkBrush = when (artworkIndex) {
            0 -> Brush.linearGradient(listOf(Color(0xFF8D3D52), Color(0xFF281321), Color(0xFFCE796F)))
            1 -> Brush.linearGradient(listOf(Color(0xFF62405D), Color(0xFF211426), Color(0xFFB8758E)))
            2 -> Brush.linearGradient(listOf(Color(0xFF9B514C), Color(0xFF301727), Color(0xFF6C3B68)))
            3 -> Brush.linearGradient(listOf(Color(0xFF55405F), Color(0xFF1D1428), Color(0xFFC17B82)))
            else -> Brush.linearGradient(listOf(Color(0xFF9A5368), Color(0xFF2B1427), Color(0xFF65405A)))
        }
        DisposableEffect(file.absolutePath) {
            val mediaPlayer = android.media.MediaPlayer()
            player = mediaPlayer
            try {
                mediaPlayer.setDataSource(file.absolutePath)
                mediaPlayer.setOnPreparedListener {
                    duration = it.duration.coerceAtLeast(0)
                    prepared = true
                    it.setVolume(volume, volume)
                }
                mediaPlayer.setOnCompletionListener {
                    playing = false
                    position = duration
                }
                mediaPlayer.setOnErrorListener { _, _, _ ->
                    error = "Audio playback failed. This format may not be supported."
                    playing = false
                    true
                }
                mediaPlayer.prepareAsync()
            } catch (e: Exception) {
                error = e.message ?: "Audio playback failed."
            }
            onDispose {
                try { mediaPlayer.release() } catch (_: Exception) {}
                player = null
            }
        }
        LaunchedEffect(prepared, playing) {
            while (prepared && playing) {
                val p = player
                if (p != null) {
                    try { position = p.currentPosition.coerceIn(0, duration.coerceAtLeast(0)) } catch (_: Exception) {}
                }
                delay(350)
            }
        }
        fun timeLabel(ms: Int): String {
            val total = (ms / 1000).coerceAtLeast(0)
            return "%d:%02d".format(total / 60, total % 60)
        }
        Column(
            Modifier.fillMaxWidth().background(Color(0xFF160D19), RoundedCornerShape(22.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("NOW PLAYING", color = Color(0xFFD99BB0), fontSize = 9.sp, letterSpacing = 2.5.sp)
                Spacer(Modifier.weight(1f))
                Text("♡", color = Color(0xFFF0C6A5), fontSize = 20.sp)
            }
            Box(
                Modifier.fillMaxWidth().height(230.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(210.dp).background(
                        Brush.radialGradient(listOf(Color(0xFF6C344C), Color(0xFF281426), Color(0xFF120B15))),
                        CircleShape
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.size(176.dp).background(artworkBrush, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(146.dp).background(Color(0xFF1B1020).copy(alpha=.28f), CircleShape))
                        Box(
                            Modifier.size(116.dp).background(
                                Brush.radialGradient(listOf(Color(0xFFE5A0A4), Color(0xFF8C405B), Color(0xFF32192D))),
                                CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (artworkIndex % 2 == 0) "♡" else "♫", color = Color(0xFFFFE8D8), fontSize = 54.sp)
                        }
                    }
                }
                Text("‹", color = Color(0xFFFFE8D8), fontSize = 25.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start=4.dp))
                Text("›", color = Color(0xFFFFE8D8), fontSize = 25.sp, modifier = Modifier.align(Alignment.CenterEnd).padding(end=4.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(file.name.substringBeforeLast('.', file.name), color = Color(0xFFFFE8D8), fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines=1, overflow=TextOverflow.Ellipsis)
                Text("A little memory, kept in a melody", color = Color(0xFFD99BB0), fontSize = 11.sp, modifier = Modifier.padding(top=3.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text("▂ ▅ ▃ ▆ ▄ ▇ ▅ ▃ ▆ ▄ ▇ ▅ ▃ ▆ ▄ ▂", color = Color(0xFFD99BB0), fontSize = 16.sp, letterSpacing = 1.sp)
            }
            Slider(
                value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                onValueChange = { value ->
                    position = value.toInt()
                    if (prepared) try { player?.seekTo(position) } catch (_: Exception) {}
                },
                valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                enabled = prepared,
                colors = SliderDefaults.colors(thumbColor = Color(0xFFE6A0B2), activeTrackColor = Color(0xFFE6A0B2), inactiveTrackColor = Color(0xFF67465B))
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(timeLabel(position), color = Color(0xFFE8D3D8), fontSize = 10.sp)
                Text(timeLabel(duration), color = Color(0xFFE8D3D8), fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(
                    enabled = prepared,
                    onClick = { try { player?.seekTo((position - 10000).coerceAtLeast(0)) } catch (_: Exception) {} }
                ) { Text("↶ 10", color = Color(0xFFE8D3D8), fontSize=12.sp) }
                Button(
                    enabled = prepared && error.isBlank(),
                    onClick = {
                        val p = player ?: return@Button
                        try {
                            if (playing) { p.pause(); playing = false }
                            else {
                                if (position >= duration && duration > 0) p.seekTo(0)
                                p.start()
                                playing = true
                            }
                        } catch (_: Exception) { error = "Unable to control audio playback." }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(62.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE6A0B2), disabledContainerColor = Color(0xFFE6A0B2).copy(alpha=.45f))
                ) { Text(if (playing) "Ⅱ" else "▶", color = Color(0xFF211321), fontSize=25.sp) }
                TextButton(
                    enabled = prepared,
                    onClick = { try { player?.seekTo((position + 10000).coerceAtMost(duration)) } catch (_: Exception) {} }
                ) { Text("10 ↷", color = Color(0xFFE8D3D8), fontSize=12.sp) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("VOL", color = Color(0xFFF0C6A5), fontSize = 9.sp, letterSpacing = 1.5.sp)
                Slider(
                    value = volume,
                    onValueChange = {
                        volume = it
                        try { player?.setVolume(it, it) } catch (_: Exception) {}
                    },
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    colors = SliderDefaults.colors(thumbColor = Color(0xFFE6A0B2), activeTrackColor = Color(0xFFE6A0B2), inactiveTrackColor = Color(0xFF67465B))
                )
            }
            if (!prepared && error.isBlank()) {
                Text("Preparing audio…", color = Color(0xFFD99BB0), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            if (error.isNotBlank()) Text(error, color = Color(0xFFFFB4AB), fontSize = 11.sp)
        }
    }

    @Composable
    private fun CollectionCard(c: CollectionInfo, count: Int, onClick: () -> Unit) {
        Surface(
            color = Color(0xFF63354D).copy(alpha=.72f),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().clickable(onClick=onClick)
        ) {
            Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = Color(0xFFB8758E).copy(alpha=.22f), shape = CircleShape, modifier = Modifier.size(54.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text(c.icon, color = Gold, fontSize = 27.sp) }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.title, color = Cream, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Text(c.subtitle, color = Color(0xFFE0B5BD), fontSize = 12.sp)
                    Spacer(Modifier.height(5.dp))
                    Text("$count memories", color = Gold, fontSize = 10.sp)
                }
                Text("›", color = Gold, fontSize = 28.sp)
            }
        }
    }

    @Composable
    private fun MemoryCard(item: MemoryItem, admin: Boolean, bearer: String, onEdit: () -> Unit, onDelete: () -> Unit, onOpen: () -> Unit) {
        Surface(color = Color(0xFF63354D).copy(alpha=.62f), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(item.date, color = Gold, fontSize = 10.sp, letterSpacing = 1.sp)
                Text(item.title, color = Cream, fontSize = 19.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top=5.dp))
                if (item.note.isNotBlank()) Text(item.note, color = Color(0xFFE0B5BD), fontSize = 13.sp, maxLines=3, overflow=TextOverflow.Ellipsis, modifier = Modifier.padding(top=5.dp))
                if (item.fileId != null) { MediaPreview(item, bearer); Text("♡  ${item.filename ?: "Attached memory"}", color = Gold, fontSize = 11.sp, modifier = Modifier.padding(top=8.dp)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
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
    val motion = rememberInfiniteTransition(label = "welcome-motion")
    val glow by motion.animateFloat(
        initialValue = 0.72f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "welcome-glow"
    )
    val drift by motion.animateFloat(
        initialValue = -10f, targetValue = 10f,
        animationSpec = infiniteRepeatable(tween(3600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "welcome-drift"
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF6A344E), Color(0xFF32182B), Ink)))) {
        Box(Modifier.align(Alignment.TopStart).offset(x = (-70).dp, y = 90.dp).size(220.dp)
            .graphicsLayer { alpha = 0.16f * glow }.background(Rose, CircleShape))
        Box(Modifier.align(Alignment.BottomEnd).offset(x = 85.dp, y = 35.dp).size(250.dp)
            .graphicsLayer { alpha = 0.12f * glow }.background(Gold, CircleShape))
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("✧", color = Gold, fontSize = 22.sp, modifier = Modifier.graphicsLayer { translationY = drift })
            Spacer(Modifier.height(20.dp))
            Text("♡", color = Gold, fontSize = 68.sp, fontWeight = FontWeight.Light,
                modifier = Modifier.graphicsLayer { scaleX = glow; scaleY = glow })
            Spacer(Modifier.height(22.dp))
            Text("A PLACE FOR", color = Color(0xFFE7C3CC), fontSize = 11.sp, letterSpacing = 5.sp)
            Spacer(Modifier.height(9.dp))
            Text("My Little", color = Cream, fontSize = 43.sp, fontWeight = FontWeight.Light)
            Text("Universe", color = Cream, fontSize = 47.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            Box(Modifier.width(54.dp).height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, Gold, Color.Transparent))))
            Spacer(Modifier.height(20.dp))
            Text(
                "Every little moment. Every treasured memory.\nA universe that belongs to us.",
                color = Color(0xFFE5C1CB), fontSize = 14.sp, lineHeight = 23.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.height(48.dp))
            Button(
                onClick = onEnter,
                modifier = Modifier.fillMaxWidth().height(58.dp).graphicsLayer { alpha = 0.94f + (glow - 0.72f) * 0.2f },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE6B9C7), contentColor = Ink),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp, pressedElevation = 2.dp)
            ) {
                Text("ENTER MY UNIVERSE  ♡", fontSize = 13.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(18.dp))
            Text("A LITTLE WORLD, MADE OF US", color = Color(0xFFB98F9E), fontSize = 9.sp, letterSpacing = 2.2.sp)
        }
    }
}
