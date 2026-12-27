package com.aaroui.videodownloader

import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebStorage
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val downloader: Downloader by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        receive(intent)
        setContent { DownloaderApp(downloader) }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }
    private fun receive(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain" && downloader.busy.isEmpty()) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            if (text.isNotBlank()) downloader.updateInput(text)
        }
    }
}

private fun tr(lang: String, fr: String, en: String, ar: String) = when(lang) {
    "en" -> en; "ar" -> ar; else -> fr
}

private val Blue = Color(0xFF2868F4)
private val Accent = Color(0xFF87AAFF)
private val Navy = Color(0xFF0B1220)
private val DarkCard = Color(0xFF152138)
private val LightBg = Color(0xFFF1F5FC)
private val lightColors = lightColorScheme(
    primary = Blue, onPrimary = Color.White, secondary = Color(0xFF2854A5),
    background = LightBg, surface = Color.White, surfaceVariant = Color(0xFFE5ECF7),
    onBackground = Color(0xFF111B30), onSurface = Color(0xFF142037),
    onSurfaceVariant = Color(0xFF52627C), outline = Color(0xFFA1B1C9)
)
private val darkColors = darkColorScheme(
    primary = Accent, onPrimary = Color(0xFF09204E), secondary = Color(0xFF7FD8CE),
    background = Navy, surface = DarkCard, surfaceVariant = Color(0xFF22324C),
    onBackground = Color(0xFFF0F5FF), onSurface = Color(0xFFF0F5FF),
    onSurfaceVariant = Color(0xFFB8C6DD), outline = Color(0xFF667C9B)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloaderApp(vm: Downloader) {
    val lang = vm.language
    val dark = when (vm.appearance) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var browserUrl by rememberSaveable { mutableStateOf("") }
    var lastInput by remember { mutableStateOf(vm.input) }
    LaunchedEffect(vm.input) {
        if (lastInput != vm.input && page != 0 && vm.busy.isEmpty()) page = 0
        lastInput = vm.input
    }
    MaterialTheme(colorScheme = if (dark) darkColors else lightColors) {
        CompositionLocalProvider(LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(Blue), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null, tint = Color.White)
                                }
                                Text("Video Downloader Pro", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        val labels = listOf(tr(lang,"Accueil","Home","الرئيسية"), tr(lang,"Navigateur","Browser","المتصفح"),
                            tr(lang,"Historique","History","السجل"), tr(lang,"Réglages","Settings","الإعدادات"))
                        val icons = listOf(Icons.Outlined.Home, Icons.Outlined.Language, Icons.Outlined.Folder, Icons.Outlined.Settings)
                        labels.forEachIndexed { i, label ->
                            NavigationBarItem(selected = page == i, onClick = { page = i }, icon = { Icon(icons[i], null) },
                                label = { Text(label, maxLines = 1) })
                        }
                    }
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    when (page) {
                        0 -> Home(vm, onBrowse = { page = 1 })
                        1 -> BrowserPage(vm, browserUrl, onLocation = { browserUrl = it },
                            select = { url -> vm.updateInput(url); page = 0 }, onDownloadStarted = { page = 0 })
                        2 -> HistoryPage(vm)
                        3 -> SettingsPage(vm, onAccount = { url -> browserUrl = url; page = 1 })
                    }
                }
            }
        }
    }
}

@Composable
private fun Home(vm: Downloader, onBrowse: () -> Unit) {
    val lang = vm.language
    val context = LocalContext.current
    val links = remember(vm.input) { Links.extract(vm.input) }
    val enabled = vm.busy.isEmpty()
    val hasYouTube = links.any { Links.platform(it) == "YouTube" }
    val qualityChoices = Quality.entries.filter { it != Quality.FAST || hasYouTube }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Color(0xFF1445B9), Color(0xFF3479FE)))).padding(22.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Outlined.DownloadForOffline, null, Modifier.size(34.dp), tint = Color.White)
                Text(tr(lang,"Vos vidéos, hors ligne.","Your videos, offline.","فيديوهاتك بلا إنترنت."), color = Color.White,
                    fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.headlineSmall)
                Text(tr(lang,"Collez un lien ou partagez-le depuis une application.","Paste a link or share it from an app.","ألصق رابطاً أو شاركه من تطبيق آخر."),
                    color = Color(0xFFE0EAFF), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr(lang,"Lien vidéo","Video link","رابط الفيديو"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = vm.input, onValueChange = vm::updateInput, modifier = Modifier.fillMaxWidth(),
                    enabled = enabled, minLines = 3, maxLines = 5, shape = RoundedCornerShape(16.dp),
                    placeholder = { Text(tr(lang,"https://… (un ou plusieurs liens)","https://… (one or more links)","https://… (رابط أو عدة روابط)")) },
                    trailingIcon = { if (vm.input.isNotBlank()) IconButton(onClick = { vm.updateInput("") }, enabled = enabled) { Icon(Icons.Outlined.Close, tr(lang,"Effacer","Clear","مسح")) } })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val pasted = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (pasted.isNotBlank()) vm.updateInput(if (vm.input.isBlank()) pasted else vm.input + "\n" + pasted)
                    }, modifier = Modifier.weight(1f), enabled = enabled) {
                        Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.width(7.dp))
                        Text(tr(lang,"Coller","Paste","لصق"))
                    }
                    OutlinedButton(onClick = { vm.analyze() }, modifier = Modifier.weight(1f), enabled = enabled && links.isNotEmpty()) {
                        Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(7.dp))
                        Text(tr(lang,"Aperçu","Preview","معاينة"))
                    }
                }
                if (links.isNotEmpty()) Text(tr(lang,"${links.size} lien(s) reconnu(s)","${links.size} recognized link(s)","${links.size} رابط"),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                if (links.any(Links::isPlaylistOnly)) {
                    Text(tr(lang,"Playlist YouTube : toutes les vidéos disponibles seront ajoutées à la file.",
                        "YouTube playlist: all available videos will be queued.",
                        "قائمة YouTube: ستضاف جميع الفيديوهات المتاحة إلى قائمة التحميل."),
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                if (links.any(Links::hasOptionalPlaylist)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = vm.includeVideoPlaylist, onCheckedChange = vm::setPlaylistMode, enabled = enabled)
                        Text(tr(lang,"Télécharger aussi toute la playlist du lien vidéo",
                            "Download the full playlist linked to the video",
                            "تحميل القائمة كاملة المرتبطة برابط الفيديو"), style = MaterialTheme.typography.bodySmall)
                    }
                }
                vm.preview?.let { p -> PreviewCard(p, lang) }
                Text(tr(lang,"Format et qualité","Format and quality","الصيغة والجودة"), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    qualityChoices.take(3).forEach { quality -> QualityChip(vm, quality, lang, Modifier.weight(1f)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    qualityChoices.drop(3).forEach { quality -> QualityChip(vm, quality, lang, Modifier.weight(1f)) }
                }
                if (hasYouTube) Text(tr(lang,"Rapide : privilégie un fichier vidéo + audio unique, jusqu’à 720p, si disponible.",
                    "Fast: prefers one combined video/audio file up to 720p when available.",
                    "سريع: يفضّل ملفاً واحداً للصوت والصورة بجودة تصل إلى 720p إن توفر."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = vm.approved, onCheckedChange = { vm.approved = it }, enabled = enabled)
                    Text(tr(lang,"Je possède ce contenu ou j'ai l'autorisation de le télécharger.",
                        "I own this content or have permission to download it.",
                        "أملك هذا المحتوى أو لدي إذن بتحميله."), style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = { vm.beginDownload() }, enabled = enabled && links.isNotEmpty() && vm.approved, modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White), shape = RoundedCornerShape(15.dp)) {
                    Icon(Icons.Outlined.FileDownload, null); Spacer(Modifier.width(8.dp))
                    Text(if(links.any { Links.playlistUrl(it, vm.includeVideoPlaylist) != null })
                        tr(lang,"Télécharger la playlist","Download playlist","تحميل القائمة")
                        else tr(lang,"Télécharger","Download","تحميل"), fontWeight = FontWeight.Bold)
                }
                if (vm.engineUpdating) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(tr(lang,"Mise à jour du moteur de téléchargement…","Updating the download engine…","جاري تحديث محرك التحميل…"))
                } else if (vm.busy.isNotEmpty()) {
                    if (vm.busy == "download") {
                        if(vm.resolvingPlaylists) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(tr(lang,"Lecture de la playlist…","Reading playlist…","جاري قراءة القائمة…"))
                        } else if (vm.youtubeProgress != null) {
                            YouTubeTransferProgress(vm.youtubeProgress!!, vm.index, vm.total, lang)
                        } else {
                            LinearProgressIndicator(progress = { vm.progress }, modifier = Modifier.fillMaxWidth().clip(CircleShape))
                            Text(tr(lang,"Téléchargement ${vm.index}/${vm.total} · ${(vm.progress*100).toInt()}%",
                              "Downloading ${vm.index}/${vm.total} · ${(vm.progress*100).toInt()}%",
                              "تحميل ${vm.index}/${vm.total} · ${(vm.progress*100).toInt()}%"))
                        }
                        OutlinedButton(onClick = { vm.cancel() }, modifier = Modifier.fillMaxWidth()) { Text(tr(lang,"Annuler","Cancel","إلغاء")) }
                    } else if (vm.busy == "preview") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(tr(lang,"Recherche des informations…","Getting media information…","جاري جلب المعلومات…"))
                    }
                }
                if (vm.notice.isNotEmpty()) Notice(vm)
            }
        }
        Text(tr(lang,"Plateformes","Platforms","المنصات"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        listOf("YouTube" to Color(0xFFDA2026), "Instagram" to Color(0xFFCE3979), "TikTok" to Color(0xFF202A3B),
            "Facebook" to Color(0xFF166FE5), "X" to Color(0xFF202A3B)).chunked(3).forEach { platforms ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                platforms.forEach { (name,color) ->
                    Card(modifier = Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), onClick = onBrowse) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(color), contentAlignment = Alignment.Center) {
                                if(name=="YouTube") Icon(Icons.Outlined.PlayArrow, null, tint = Color.White)
                                else Text(if(name=="Facebook") "f" else if(name=="TikTok") "♪" else if(name=="Instagram") "◎" else "X", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                            }
                            Text(name, maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Text(tr(lang,"Les liens privés ou protégés ne sont pas pris en charge. Certains liens publics peuvent aussi être indisponibles.",
            "Private or protected links are not supported. Some public links may also be unavailable.",
            "الروابط الخاصة أو المحمية غير مدعومة. بعض الروابط العامة قد تكون غير متاحة أيضاً."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun YouTubeTransferProgress(state: TransferSnapshot, index: Int, total: Int, lang: String) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val downloading = state.stage in listOf(TransferStage.VIDEO, TransferStage.AUDIO, TransferStage.MEDIA)
    val waiting = downloading && now - state.lastActivityMs > 15000
    val stageName = when (state.stage) {
        TransferStage.PREPARING -> tr(lang,"Préparation du lien…","Preparing link…","جاري تجهيز الرابط…")
        TransferStage.VIDEO -> tr(lang,"Téléchargement vidéo","Downloading video","تحميل الفيديو")
        TransferStage.AUDIO -> tr(lang,"Téléchargement audio","Downloading audio","تحميل الصوت")
        TransferStage.MEDIA -> tr(lang,"Téléchargement du fichier","Downloading media","تحميل الملف")
        TransferStage.RETRYING -> tr(lang,"Reconnexion au serveur…","Reconnecting to server…","جاري إعادة الاتصال…")
        TransferStage.MERGING -> tr(lang,"Fusion de la vidéo et du son…","Merging video and audio…","جاري دمج الفيديو والصوت…")
        TransferStage.CONVERTING -> tr(lang,"Conversion audio…","Converting audio…","جاري تحويل الصوت…")
        TransferStage.PROCESSING -> tr(lang,"Traitement du fichier…","Processing file…","جاري معالجة الملف…")
        TransferStage.SAVING -> tr(lang,"Enregistrement dans le téléphone…","Saving to phone…","جاري الحفظ في الهاتف…")
        TransferStage.COMPLETE -> tr(lang,"Terminé","Complete","اكتمل")
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(tr(lang,"Fichier $index/$total","File $index/$total","الملف $index/$total"), style = MaterialTheme.typography.labelLarge)
        if (state.known) Text(if (state.stage == TransferStage.COMPLETE) "100%" else "~${(state.overall * 100).toInt()}%",
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
    if (state.known) {
        LinearProgressIndicator(progress = { state.overall }, modifier = Modifier.fillMaxWidth().clip(CircleShape))
    } else {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(CircleShape))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stageName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (downloading && state.parts > 1) Text("${state.part}/${state.parts}", style = MaterialTheme.typography.labelMedium)
    }
    if (waiting) {
        Text(tr(lang,"En attente de nouvelles données. Le téléchargement reste actif.",
            "Waiting for more data. The download is still active.",
            "في انتظار وصول بيانات جديدة. التحميل ما زال جارياً."),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    } else if (downloading) {
        val speed = state.speedBytes?.let {
            if (it >= 1024 * 1024) String.format(Locale.US,"%.1f MB/s", it / (1024 * 1024))
            else String.format(Locale.US,"%.0f KB/s", it / 1024)
        }
        val eta = state.etaSeconds?.let { tr(lang,"Étape :","Stage:","المرحلة:") + " " + String.format(Locale.US,"%d:%02d", it / 60, it % 60) }
        val summary = listOfNotNull(speed, eta).joinToString(" · ")
        if (summary.isNotEmpty()) Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun QualityChip(vm: Downloader, quality: Quality, lang: String, modifier: Modifier) {
    val label = when (quality) {
        Quality.BEST -> tr(lang,"Max","Best","الأفضل")
        Quality.AUDIO -> "MP3"
        Quality.FAST -> tr(lang,"Rapide","Fast","سريع")
        else -> "${quality.code}p"
    }
    FilterChip(selected = vm.quality == quality, onClick = { vm.quality = quality },
        label = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(label, maxLines = 1) } },
        enabled = vm.busy.isEmpty(), modifier = modifier)
}

@Composable
private fun PreviewCard(preview: Preview, lang: String) {
    Surface(shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(width = 100.dp, height = 76.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.PlayCircle, null, tint = MaterialTheme.colorScheme.primary)
                preview.thumbnail?.let { AsyncImage(model = it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(preview.platform, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Text(preview.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(preview.uploader, if(preview.duration>0) "${preview.duration / 60}:%02d".format(preview.duration % 60) else "").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                preview.playlistCount?.let { count ->
                    Text(tr(lang,"${count} vidéo(s) disponibles","${count} available video(s)","${count} فيديو متاح"),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    if (preview.unavailable > 0) Text(tr(lang,"${preview.unavailable} indisponible(s)",
                        "${preview.unavailable} unavailable","${preview.unavailable} غير متاح"),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun Notice(vm: Downloader) {
    val l = vm.language
    val context = LocalContext.current
    val message = when(vm.notice) {
        "complete" -> tr(l,"Téléchargement terminé. Retrouvez vos fichiers dans Historique.","Download complete. Find your files in History.","اكتمل التحميل. تجد الملفات في السجل.")
        "partial" -> tr(l,"Certains fichiers ont été téléchargés.","Some files were downloaded.","تم تنزيل بعض الملفات.")
        "cancelled" -> tr(l,"Téléchargement annulé.","Download canceled.","تم إلغاء التحميل.")
        "invalid" -> tr(l,"Lien HTTPS non reconnu.","Unrecognized HTTPS link.","رابط HTTPS غير معروف.")
        "rights" -> tr(l,"Confirmez votre autorisation.","Confirm you have permission.","أكد أن لديك الإذن.")
        "preview_error" -> tr(l,"Aperçu indisponible pour ce lien.","Preview unavailable for this link.","المعاينة غير متاحة لهذا الرابط.")
        else -> tr(l,"Impossible de terminer le téléchargement.","Unable to complete the download.","تعذر إكمال التحميل.")
    }
    Surface(color = if(vm.notice == "complete") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(message, fontWeight = FontWeight.Medium)
            if(vm.detail.isNotEmpty()) {
                Text(vm.detail, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Video Downloader Pro", vm.detail))
                }) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(l,"Copier l’erreur","Copy error","نسخ الخطأ"))
                }
            }
        }
    }
}

@Composable
private fun HistoryPage(vm: Downloader) {
    val lang = vm.language
    val ctx = LocalContext.current
    var removing by remember { mutableStateOf<Downloaded?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tr(lang,"Téléchargements","Downloads","التحميلات"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Downloads / VideoDownloaderPro", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (vm.history.isEmpty()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.FolderOpen, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Text(tr(lang,"Aucun téléchargement","No downloads yet","لا توجد تحميلات"), fontWeight = FontWeight.SemiBold)
            }
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(vm.history, key = { it.uri }) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(17.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(if(item.mime.startsWith("audio")) Icons.Outlined.MusicNote else Icons.Outlined.Movie, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text("${String.format(Locale.US, "%.1f", item.bytes / 1048576.0)} MB · ${DateFormat.getDateInstance().format(Date(item.timestamp))}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { sendIntent(ctx, Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(item.uri), item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), lang) }) {
                            Icon(Icons.Outlined.PlayArrow, tr(lang,"Ouvrir","Open","فتح"))
                        }
                        IconButton(onClick = { sendIntent(ctx, Intent.createChooser(Intent(Intent.ACTION_SEND).setType(item.mime).putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), tr(lang,"Partager","Share","مشاركة")), lang) }) {
                            Icon(Icons.Outlined.Share, tr(lang,"Partager","Share","مشاركة"))
                        }
                        IconButton(onClick = { removing = item }) { Icon(Icons.Outlined.DeleteOutline, tr(lang,"Supprimer","Remove","حذف")) }
                    }
                }
            }
        }
    }
    removing?.let { item ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(tr(lang,"Supprimer ce téléchargement ?","Remove this download?","حذف هذا التحميل؟")) },
            text = { Text(tr(lang,"Retirez l'entrée ou supprimez aussi le fichier du téléphone.","Remove the history entry or delete the file from your phone too.","احذف السجل فقط أو الملف أيضاً من الهاتف.")) },
            confirmButton = { TextButton(onClick = { vm.remove(item, true); removing = null }) { Text(tr(lang,"Supprimer le fichier","Delete file","حذف الملف")) } },
            dismissButton = { TextButton(onClick = { vm.remove(item, false); removing = null }) { Text(tr(lang,"Historique seulement","History only","السجل فقط")) } })
    }
}

private fun sendIntent(ctx: Context, intent: Intent, lang: String) {
    try { ctx.startActivity(intent) } catch (_: Exception) {
        Toast.makeText(ctx, tr(lang,"Aucune application disponible ou fichier absent.","No available app or file missing.","لا يوجد تطبيق مناسب أو الملف غير موجود."), Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun SettingsPage(vm: Downloader, onAccount: (String) -> Unit) {
    val lang = vm.language
    val context = LocalContext.current
    var clearSessions by remember { mutableStateOf(false) }
    if (clearSessions) AlertDialog(
        onDismissRequest = { clearSessions = false },
        title = { Text(tr(lang,"Effacer les sessions web ?","Clear web sessions?","مسح جلسات المتصفح؟")) },
        text = { Text(tr(lang,"Vous serez déconnecté des sites du navigateur. Vos fichiers et votre historique de téléchargement seront conservés.",
            "You will be signed out of sites in the in-app browser. Downloaded files and download history are kept.",
            "سيتم تسجيل الخروج من مواقع المتصفح داخل التطبيق، مع الاحتفاظ بالملفات وسجل التنزيل.")) },
        confirmButton = { TextButton(onClick = {
            clearSessions = false
            CookieManager.getInstance().removeAllCookies {
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                Toast.makeText(context, tr(lang,"Sessions effacées","Sessions cleared","تم مسح الجلسات"), Toast.LENGTH_SHORT).show()
            }
        }) { Text(tr(lang,"Effacer","Clear","مسح")) } },
        dismissButton = { TextButton(onClick = { clearSessions = false }) { Text(tr(lang,"Annuler","Cancel","إلغاء")) } }
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(tr(lang,"Réglages","Settings","الإعدادات"), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(tr(lang,"Langue","Language","اللغة"), fontWeight = FontWeight.Bold)
                listOf("fr" to "Français", "en" to "English", "ar" to "العربية").forEach { (code, title) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = vm.language == code, onClick = { vm.setLang(code) })
                        Text(title)
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text(tr(lang,"Apparence","Appearance","المظهر"), fontWeight = FontWeight.Bold)
                listOf("system" to tr(lang,"Système","System","النظام"), "light" to tr(lang,"Clair","Light","فاتح"), "dark" to tr(lang,"Sombre","Dark","داكن")).forEach { (code,title) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = vm.appearance == code, onClick = { vm.setTheme(code) })
                        Text(title)
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(lang,"Comptes","Accounts","الحسابات"), fontWeight = FontWeight.Bold)
                Text(tr(lang,"Connectez-vous sur les sites officiels. La session reste dans le navigateur de l’application.",
                    "Sign in on the official sites. The session stays in the in-app browser.",
                    "سجّل الدخول في المواقع الرسمية. تبقى الجلسة في متصفح التطبيق."),
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { onAccount(OfficialMedia.INSTAGRAM_LOGIN) }, modifier = Modifier.fillMaxWidth(), enabled = vm.busy.isEmpty()) {
                    Icon(Icons.Outlined.AccountCircle, null); Spacer(Modifier.width(8.dp)); Text("Instagram")
                }
                OutlinedButton(onClick = { onAccount(OfficialMedia.FACEBOOK_LOGIN) }, modifier = Modifier.fillMaxWidth(), enabled = vm.busy.isEmpty()) {
                    Icon(Icons.Outlined.AccountCircle, null); Spacer(Modifier.width(8.dp)); Text("Facebook")
                }
                Text(tr(lang,"La connexion permet la navigation autorisée. Seuls les téléchargements proposés par le site peuvent utiliser cette session. Gérez vos comptes sur le site officiel.",
                    "Login enables authorized browsing. Only downloads offered by the site can use this session. Manage accounts on the official website.",
                    "الدخول يتيح التصفح المصرّح به. تستخدم الجلسة فقط للتنزيلات التي يوفرها الموقع. أدِر حسابك عبر الموقع الرسمي."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { clearSessions = true }, enabled = vm.busy.isEmpty()) {
                    Text(tr(lang,"Effacer les sessions web","Clear web sessions","مسح جلسات المتصفح"))
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(lang,"Moteur de téléchargement","Download engine","محرك التحميل"), fontWeight = FontWeight.Bold)
                Text("yt-dlp " + vm.engineVersion.ifBlank { tr(lang,"(intégré)","(bundled)","(مدمج)") },
                    style = MaterialTheme.typography.bodyMedium)
                Text(tr(lang,"Vérification automatique quotidienne. Utilisez le bouton pour forcer une mise à jour.",
                    "Checks for updates daily. Use the button to check now.",
                    "التحقق من التحديثات يومياً. استعمل الزر للتحقق الآن."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = vm::updateEngine, enabled = vm.busy.isEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(tr(lang,"Mettre à jour","Update engine","تحديث المحرك"))
                }
                if (vm.engineUpdating || vm.busy == "engine") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (vm.engineStatus.isNotBlank()) {
                    Text(when(vm.engineStatus) {
                        "updated" -> tr(lang,"Moteur mis à jour.","Engine updated.","تم تحديث المحرك.")
                        "up_to_date" -> tr(lang,"Moteur déjà à jour.","Engine is up to date.","المحرك مُحدَّث.")
                        else -> tr(lang,"Mise à jour indisponible. Le moteur précédent est conservé si possible.",
                            "Update unavailable. The previous engine is kept if possible.",
                            "التحديث غير متاح. تم الاحتفاظ بالمحرك السابق إن أمكن.")
                    }, style = MaterialTheme.typography.bodySmall)
                    if (vm.engineDetail.isNotBlank()) Text(vm.engineDetail, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        HorizontalDivider()
        Text("Video Downloader Pro · 0.3.0", fontWeight = FontWeight.Medium)
        Text(tr(lang,"Les fichiers sont enregistrés dans Downloads/VideoDownloaderPro. Gardez l'application ouverte pendant le téléchargement. Les comptes sont facultatifs.",
            "Files are saved in Downloads/VideoDownloaderPro. Keep the app open during downloads. Accounts are optional.",
            "تُحفظ الملفات في Downloads/VideoDownloaderPro. اترك التطبيق مفتوحاً أثناء التحميل. الحسابات اختيارية."),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserPage(vm: Downloader, startUrl: String, onLocation: (String) -> Unit,
                        select: (String) -> Unit, onDownloadStarted: () -> Unit) {
    val lang = vm.language
    val context = LocalContext.current
    var address by remember { mutableStateOf(startUrl) }
    var current by remember { mutableStateOf(startUrl) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pending by remember { mutableStateOf<OfficialDownload?>(null) }
    pending?.let { download ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(tr(lang,"Enregistrer cette vidéo ?","Save this video?","حفظ هذا الفيديو؟")) },
            text = { Text(tr(lang,"Confirmez que vous avez l’autorisation d’enregistrer le fichier proposé par le site.",
                "Confirm that you have permission to save the file offered by the site.",
                "أكّد أن لديك إذناً بحفظ الملف الذي يتيحه الموقع.")) },
            confirmButton = { TextButton(onClick = {
                pending = null
                vm.downloadOfficialVideo(download.url, download.disposition, download.mime, download.userAgent)
                onDownloadStarted()
            }, enabled = vm.busy.isEmpty()) { Text(tr(lang,"Enregistrer","Save","حفظ")) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(tr(lang,"Annuler","Cancel","إلغاء")) } }
        )
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(tr(lang,"Navigateur","Browser","المتصفح"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { webView?.takeIf { it.canGoBack() }?.goBack() }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(lang,"Retour","Back","رجوع")) }
                OutlinedTextField(value = address, onValueChange = { address = it }, modifier = Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("https://…") }, shape = RoundedCornerShape(12.dp))
                IconButton(onClick = { if (address.startsWith("https://")) { current = address; onLocation(address); webView?.loadUrl(address) } }) { Icon(Icons.Outlined.ArrowForward, tr(lang,"Ouvrir","Go","افتح")) }
            }
            listOf("YouTube" to "https://www.youtube.com/", "Instagram" to "https://www.instagram.com/", "TikTok" to "https://www.tiktok.com/",
                "Facebook" to "https://www.facebook.com/", "X" to "https://x.com/").chunked(3).forEach { platforms ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                    platforms.forEach { (name,url) ->
                        OutlinedButton(onClick = { address = url; current = url; onLocation(url); webView?.loadUrl(url) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 1.dp)) { Text(name, maxLines = 1, fontSize = MaterialTheme.typography.labelSmall.fontSize) }
                    }
                }
            }
            val selectedUrl = if (OfficialMedia.isOfficialSite(current)) OfficialMedia.publicPostUrl(current)
                else current.takeIf { Links.extract(it).isNotEmpty() }
            Button(onClick = { selectedUrl?.let(select) }, enabled = selectedUrl != null && vm.busy.isEmpty(), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Link, null); Spacer(Modifier.width(8.dp)); Text(tr(lang,"Utiliser ce lien","Use this link","استعمال الرابط"))
            }
        }
        if (OfficialMedia.isOfficialSite(current)) Text(tr(lang,
            "Utilisez le bouton de téléchargement officiel s’il est proposé. « Utiliser ce lien » emploie le moteur public.",
            "Use the official download option if offered. “Use this link” uses the public download engine.",
            "استعمل خيار التنزيل الرسمي إن كان متاحاً. استعمال الرابط يشغّل محرك التنزيل العام."),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 14.dp))
        if (current.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(tr(lang,"Choisissez une plateforme ou collez un lien HTTPS.","Choose a platform or paste an HTTPS link.","اختر منصة أو ألصق رابط HTTPS."),
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(22.dp))
        }
        else AndroidView(modifier = Modifier.weight(1f).fillMaxWidth(), factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.saveFormData = false
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                setDownloadListener { url, userAgent, disposition, mime, _ ->
                    if (vm.busy.isEmpty() && OfficialMedia.isOfficialSite(this.url.orEmpty()) &&
                        OfficialMedia.isTrustedDownload(url) &&
                        OfficialMedia.isVideoResponse(mime, URLUtil.guessFileName(url, disposition, mime))) {
                        pending = OfficialDownload(url, disposition, mime, userAgent)
                    } else {
                        Toast.makeText(context, tr(lang,"Ce téléchargement n’est pas pris en charge.",
                            "This download is not supported.","هذا التنزيل غير مدعوم."), Toast.LENGTH_SHORT).show()
                    }
                }
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.url.scheme != "https"
                    override fun onPageFinished(view: WebView, url: String) { if (url.startsWith("https://")) { current = url; address = url; onLocation(url) } }
                }
                webView = this
                loadUrl(current)
            }
        }, onRelease = { view -> CookieManager.getInstance().flush(); view.stopLoading(); view.destroy(); webView = null })
    }
}

private data class OfficialDownload(val url: String, val disposition: String?, val mime: String?, val userAgent: String?)
