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
import android.webkit.WebResourceError
import android.webkit.WebResourceResponse
import android.webkit.WebChromeClient
import android.webkit.RenderProcessGoneDetail
import android.graphics.Bitmap
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebSettings
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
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
    // Keep only the current session in memory; do not persist authentication URLs.
    var browserUrl by remember { mutableStateOf("") }
    var browserReturnPage by rememberSaveable { mutableIntStateOf(0) }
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
                    if (page != 1) TopAppBar(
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
                    if (page != 1) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        val labels = listOf(tr(lang,"Accueil","Home","الرئيسية"), tr(lang,"Navigateur","Browser","المتصفح"),
                            tr(lang,"Historique","History","السجل"), tr(lang,"Réglages","Settings","الإعدادات"))
                        val icons = listOf(Icons.Outlined.Home, Icons.Outlined.Language, Icons.Outlined.Folder, Icons.Outlined.Settings)
                        labels.forEachIndexed { i, label ->
                            NavigationBarItem(selected = page == i, onClick = {
                                if (i == 1) browserReturnPage = page
                                page = i
                            }, icon = { Icon(icons[i], null) },
                                label = { Text(label, maxLines = 1) })
                        }
                    }
                }
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    when (page) {
                        0 -> Home(vm, onBrowse = { browserReturnPage = 0; page = 1 })
                        1 -> BrowserPage(vm, browserUrl, onLocation = { browserUrl = it },
                            select = { url -> vm.updateInput(url); page = 0 }, onDownloadStarted = { page = 0 },
                            onClose = { page = browserReturnPage })
                        2 -> HistoryPage(vm)
                        3 -> SettingsPage(vm, onAccount = { url ->
                            browserUrl = url; browserReturnPage = 3; page = 1
                        })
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
    val hasMeta = links.any(MetaSession::isMetaLink)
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
                    OutlinedButton(onClick = { vm.analyze() }, modifier = Modifier.weight(1f), enabled = enabled && links.isNotEmpty() && !vm.useMetaSession) {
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
                if (links.any { Links.platform(it) != "YouTube" } && vm.quality.code > 0) Text(tr(lang,
                    "Qualité selon les versions disponibles ; la résolution d’origine peut être utilisée si nécessaire.",
                    "Quality depends on available formats; the original resolution may be used when necessary.",
                    "الجودة حسب الصيغ المتاحة، وقد تُستخدم الدقة الأصلية عند الحاجة."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (hasMeta) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = vm.useMetaSession, onCheckedChange = vm::setMetaSession, enabled = enabled)
                        Text(tr(lang,"Utiliser ma session locale (Instagram/Facebook)",
                            "Use my local Instagram/Facebook session","استعمال جلسة حسابي المحلية (Instagram/Facebook)"),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    if (vm.useMetaSession) Text(tr(lang,
                        "Connexion dans Comptes requise. La session est utilisée uniquement pour la requête autorisée sur le site officiel. La disponibilité dépend du site.",
                        "Sign in from Accounts first. The session is used only for your authorized request to the official site. Availability depends on the site.",
                        "سجّل الدخول من الحسابات أولاً. تُستخدم الجلسة فقط للطلب المصرّح به على الموقع الرسمي. التوفر مرتبط بالموقع."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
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
        Text(tr(lang,"Les liens soumis à des restrictions peuvent rester indisponibles, même avec une session. Aucun contournement de DRM.",
            "Restricted links may remain unavailable even with a session. DRM is not bypassed.",
            "قد تظل الروابط المقيّدة غير متاحة حتى مع الجلسة. لا يتم تجاوز حماية DRM."),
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
    var igSession by remember { mutableStateOf(detectLocalSession("www.instagram.com")) }
    var fbSession by remember { mutableStateOf(detectLocalSession("www.facebook.com")) }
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
                igSession = false
                fbSession = false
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
                Text(tr(lang,"Connectez-vous sur les sites officiels dans le navigateur intégré. La session reste sur cet appareil.",
                    "Sign in on the official websites inside the app. The session stays on this device.",
                    "سجّل الدخول في المواقع الرسمية داخل التطبيق. تبقى الجلسة على هذا الجهاز."),
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { onAccount(OfficialMedia.INSTAGRAM_LOGIN) }, modifier = Modifier.fillMaxWidth(), enabled = vm.busy.isEmpty()) {
                    Icon(Icons.Outlined.AccountCircle, null); Spacer(Modifier.width(8.dp)); Text("Instagram")
                }
                SessionIndicator(igSession, lang)
                OutlinedButton(onClick = { onAccount(OfficialMedia.FACEBOOK_LOGIN) }, modifier = Modifier.fillMaxWidth(), enabled = vm.busy.isEmpty()) {
                    Icon(Icons.Outlined.AccountCircle, null); Spacer(Modifier.width(8.dp)); Text("Facebook")
                }
                SessionIndicator(fbSession, lang)
                Text(tr(lang,"Après connexion, collez le lien autorisé et cochez « Utiliser ma session locale ». La session externe n’est pas utilisable ici.",
                    "After sign-in, paste the authorized link and select ‘Use my local session’. External browser sessions are not available here.",
                    "بعد تسجيل الدخول، ألصق الرابط المصرّح به واختر استعمال جلستي المحلية. جلسة المتصفح الخارجي غير متاحة هنا."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { onAccount("") }, modifier = Modifier.fillMaxWidth(), enabled = vm.busy.isEmpty()) {
                    Icon(Icons.Outlined.Language, null); Spacer(Modifier.width(8.dp))
                    Text(tr(lang,"Navigateur intégré","In-app browser","المتصفح المدمج"))
                }
                TextButton(onClick = { clearSessions = true }, enabled = vm.busy.isEmpty()) {
                    Text(tr(lang,"Effacer les sessions intégrées","Clear in-app sessions","مسح جلسات المتصفح المدمج"))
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
        Text("Video Downloader Pro · 0.3.3", fontWeight = FontWeight.Medium)
        Text(tr(lang,"Les fichiers sont enregistrés dans Downloads/VideoDownloaderPro. Gardez l'application ouverte pendant le téléchargement. Les comptes sont facultatifs.",
            "Files are saved in Downloads/VideoDownloaderPro. Keep the app open during downloads. Accounts are optional.",
            "تُحفظ الملفات في Downloads/VideoDownloaderPro. اترك التطبيق مفتوحاً أثناء التحميل. الحسابات اختيارية."),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun detectLocalSession(host: String): Boolean = runCatching {
    MetaSession.hasSession(host, CookieManager.getInstance().getCookie("https://$host/"))
}.getOrDefault(false)

@Composable
private fun SessionIndicator(detected: Boolean, lang: String) {
    Text(if (detected) tr(lang,"Session détectée (à vérifier)","Session detected (not verified)","تم رصد جلسة (غير مؤكدة)")
        else tr(lang,"Aucune session locale","No local session","لا توجد جلسة محلية"),
        style = MaterialTheme.typography.labelSmall,
        color = if (detected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun applyBrowserCookiePolicy(view: WebView, url: String) {
    // Cross-site cookies are enabled only during official Meta browsing to
    // support ordinary account redirects; other sites retain the default policy.
    CookieManager.getInstance().setAcceptThirdPartyCookies(view, OfficialMedia.isOfficialSite(url))
}

private fun openExternalBrowser(context: Context, url: String, lang: String) {
    if (!BrowserNavigation.isSafeHttps(url)) return
    try {
        CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setShareState(CustomTabsIntent.SHARE_STATE_ON)
            .build()
            .launchUrl(context, Uri.parse(url))
    } catch (_: Exception) {
        sendIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)), lang)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowserPage(vm: Downloader, startUrl: String, onLocation: (String) -> Unit,
                        select: (String) -> Unit, onDownloadStarted: () -> Unit, onClose: () -> Unit) {
    val lang = vm.language
    val context = LocalContext.current
    var address by remember { mutableStateOf(startUrl) }
    var current by remember { mutableStateOf(startUrl) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pending by remember { mutableStateOf<OfficialDownload?>(null) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    var rendererGone by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    var blank by remember { mutableStateOf(false) }
    var pageSerial by remember { mutableIntStateOf(0) }
    var failureCode by remember { mutableStateOf("") }
    val providerVersion = remember { runCatching { WebView.getCurrentWebViewPackage()?.versionName }.getOrNull().orEmpty() }
    val platforms = listOf("YouTube" to "https://www.youtube.com/",
        "Instagram" to OfficialMedia.INSTAGRAM_LOGIN, "Facebook" to OfficialMedia.FACEBOOK_LOGIN,
        "TikTok" to "https://www.tiktok.com/", "X" to "https://x.com/")
    val selectedUrl = if (OfficialMedia.isOfficialSite(current)) OfficialMedia.publicPostUrl(current)
        else current.takeIf { Links.extract(it).isNotEmpty() }
    fun navigate(url: String) {
        if (!BrowserNavigation.isSafeHttps(url)) return
        current = url
        address = url
        onLocation(url)
        failure = false
        failureCode = ""
        blank = false
        slow = false
        loading = true
        loadProgress = 0
        if (rendererGone) rendererGone = false
        else webView?.let { applyBrowserCookiePolicy(it, url); it.loadUrl(url) }
    }
    fun goBack() {
        if (!rendererGone && webView?.canGoBack() == true) webView?.goBack() else onClose()
    }
    fun openBrowser() {
        BrowserNavigation.externalUrl(current)?.let { openExternalBrowser(context, it, lang) }
    }
    BackHandler { goBack() }
    LaunchedEffect(loading, current) {
        slow = false
        if (loading) {
            delay(15_000)
            slow = true
        }
    }
    // A successful HTTP request can still leave an empty page. Check only
    // whether any rendered text or interactive element exists, never its content.
    LaunchedEffect(loading, current, pageSerial, webView, failure) {
        val view = webView
        val serial = pageSerial
        if (!loading && !failure && view != null && OfficialMedia.isOfficialSite(current)) {
            delay(8_000)
            runCatching {
                view.evaluateJavascript("(function(){var b=document.body;if(!b)return true;var t=(b.innerText||'').trim();var e=b.querySelector('input,button,a,video,img,canvas,iframe');return t.length===0&&!e;})()") { result ->
                    if (pageSerial == serial && webView === view && !loading && !failure) blank = result == "true"
                }
            }
        }
    }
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
    if (editing) AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text(tr(lang,"Adresse web","Web address","عنوان الموقع")) },
        text = { OutlinedTextField(value = address, onValueChange = { address = it },
            singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://…") }) },
        confirmButton = { TextButton(onClick = { editing = false; navigate(address.trim()) },
            enabled = BrowserNavigation.isSafeHttps(address.trim())) { Text(tr(lang,"Ouvrir","Go","افتح")) } },
        dismissButton = { TextButton(onClick = { editing = false }) { Text(tr(lang,"Annuler","Cancel","إلغاء")) } }
    )

    Column(Modifier.fillMaxSize()) {
        // Only a compact toolbar remains; application tabs and headers are hidden.
        Row(Modifier.fillMaxWidth().height(56.dp).background(MaterialTheme.colorScheme.surface),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, tr(lang,"Fermer","Close","إغلاق")) }
            IconButton(onClick = ::goBack, enabled = current.isNotBlank()) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr(lang,"Retour","Back","رجوع")) }
            TextButton(onClick = { address = current; editing = true }, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text(BrowserNavigation.displayHost(current) ?: tr(lang,"Adresse web","Web address","عنوان الموقع"),
                    overflow = TextOverflow.Ellipsis, maxLines = 1)
            }
            IconButton(onClick = ::openBrowser, enabled = BrowserNavigation.externalUrl(current) != null) {
                Icon(Icons.Outlined.OpenInBrowser, tr(lang,"Ouvrir dans le navigateur","Open in browser","افتح في متصفح الهاتف"))
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr(lang,"Options","Options","خيارات")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(tr(lang,"Actualiser","Reload","إعادة التحميل")) },
                        onClick = { menu = false; navigate(current) }, enabled = current.isNotBlank())
                    DropdownMenuItem(text = { Text(tr(lang,"Utiliser ce lien","Use this link","استعمال الرابط")) },
                        onClick = { menu = false; selectedUrl?.let(select) },
                        enabled = selectedUrl != null && vm.busy.isEmpty())
                    HorizontalDivider()
                    platforms.forEach { (name, url) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { menu = false; navigate(url) })
                    }
                }
            }
        }
        if (loading) LinearProgressIndicator(progress = { loadProgress / 100f }, modifier = Modifier.fillMaxWidth())
        if (current.isBlank()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr(lang,"Choisissez un site","Choose a site","اختر موقعاً"), style = MaterialTheme.typography.titleLarge)
                platforms.forEach { (name, url) ->
                    OutlinedButton(onClick = { navigate(url) }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                }
                Text(tr(lang,"Si un site refuse la connexion intégrée, ouvrez-le dans votre navigateur avec l'icône en haut.",
                    "If a site rejects embedded sign-in, open it in your browser using the top icon.",
                    "إذا رفض الموقع تسجيل الدخول المدمج، افتحه في متصفح الهاتف من الأيقونة بالأعلى."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
                if (!rendererGone) AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                    WebView(ContextThemeWrapper(ctx, android.R.style.Theme_Material_Light_NoActionBar)).apply {
                        isForceDarkAllowed = false
                        setBackgroundColor(android.graphics.Color.WHITE)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.saveFormData = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.setSupportMultipleWindows(false)
                        CookieManager.getInstance().setAcceptCookie(true)
                        applyBrowserCookiePolicy(this, current)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) { loadProgress = newProgress }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val url = request.url.toString()
                                if (!request.isForMainFrame) return request.url.scheme !in setOf("https", "about", "data", "blob")
                                if (!BrowserNavigation.isSafeHttps(url)) return true
                                applyBrowserCookiePolicy(view, url)
                                return false
                            }
                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                failure = false; failureCode = ""; blank = false; slow = false; loading = true
                                pageSerial++
                                applyBrowserCookiePolicy(view, url)
                                if (BrowserNavigation.isSafeHttps(url)) { current = url; address = url; onLocation(url) }
                            }
                            override fun onPageFinished(view: WebView, url: String) {
                                loading = false
                                if (BrowserNavigation.isSafeHttps(url)) { current = url; address = url; onLocation(url) }
                                CookieManager.getInstance().flush()
                            }
                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) { failure = true; loading = false; failureCode = "WebView ${error.errorCode}" }
                            }
                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                                if (request.isForMainFrame && errorResponse.statusCode >= 400) { failure = true; loading = false; failureCode = "HTTP ${errorResponse.statusCode}" }
                            }
                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                rendererGone = true; failure = true; loading = false; failureCode = "WebView renderer"
                                return true
                            }
                        }
                        setDownloadListener { url, userAgent, disposition, mime, _ ->
                            if (vm.busy.isEmpty() && OfficialMedia.isOfficialSite(this.url.orEmpty()) &&
                                OfficialMedia.isTrustedDownload(url) &&
                                OfficialMedia.isVideoResponse(mime, URLUtil.guessFileName(url, disposition, mime))) {
                                pending = OfficialDownload(url, disposition, mime, userAgent)
                            } else {
                                Toast.makeText(ctx, tr(lang,"Ce téléchargement n’est pas pris en charge.",
                                    "This download is not supported.","هذا التنزيل غير مدعوم."), Toast.LENGTH_SHORT).show()
                            }
                        }
                        webView = this
                        loadUrl(current)
                    }
                }, onRelease = { view ->
                    CookieManager.getInstance().flush()
                    try { view.stopLoading() } catch (_: Exception) {}
                    view.destroy()
                    if (webView === view) webView = null
                })
                if (failure) Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(24.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr(lang,"La page ne s’est pas chargée.","The page did not load.","تعذر تحميل الصفحة."),
                        style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(tr(lang,"Certains sites bloquent la connexion dans un navigateur intégré.",
                        "Some sites block sign-in in embedded browsers.","بعض المواقع تمنع تسجيل الدخول داخل المتصفح المدمج."),
                        style = MaterialTheme.typography.bodyMedium)
                    if (failureCode.isNotBlank()) Text(failureCode, style = MaterialTheme.typography.labelSmall)
                    if (providerVersion.isNotBlank()) Text("WebView $providerVersion", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = ::openBrowser, enabled = BrowserNavigation.externalUrl(current) != null) {
                        Text(tr(lang,"Ouvrir dans le navigateur","Open in browser","افتح في متصفح الهاتف"))
                    }
                    OutlinedButton(onClick = { navigate(current) }) { Text(tr(lang,"Réessayer","Retry","إعادة المحاولة")) }
                }
                else if (blank) Surface(modifier = Modifier.align(Alignment.TopCenter).padding(8.dp), tonalElevation = 4.dp,
                    shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(tr(lang,"Page vide après chargement","Empty page after loading","صفحة فارغة بعد التحميل"),
                            fontWeight = FontWeight.Medium)
                        if (providerVersion.isNotBlank()) Text("WebView $providerVersion", style = MaterialTheme.typography.labelSmall)
                        TextButton(onClick = { navigate(current) }) { Text(tr(lang,"Réessayer","Retry","إعادة المحاولة")) }
                    }
                }
                else if (slow) Surface(modifier = Modifier.align(Alignment.TopCenter).padding(8.dp), tonalElevation = 4.dp,
                    shape = RoundedCornerShape(12.dp)) {
                    TextButton(onClick = ::openBrowser) {
                        Text(tr(lang,"Chargement lent · ouvrir dans le navigateur","Slow loading · open in browser","تحميل بطيء · افتح في متصفح الهاتف"))
                    }
                }
            }
        }
    }
}

private data class OfficialDownload(val url: String, val disposition: String?, val mime: String?, val userAgent: String?)
