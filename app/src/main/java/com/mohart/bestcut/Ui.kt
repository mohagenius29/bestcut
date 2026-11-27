@file:OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)

package com.mohart.bestcut

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

val Poppins = FontFamily(Font(R.font.poppins_bold, FontWeight.Bold))
private val Coral = Color(0xFFFF5C4D)
private val Mint = Color(0xFF5BE3B0)

@Composable
fun BestCutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Coral,
            onPrimary = Color(0xFF1B0805),
            secondary = Mint,
            background = Color(0xFF101418),
            surface = Color(0xFF1A1F26),
            surfaceVariant = Color(0xFF262C35),
            onBackground = Color(0xFFECE9E2),
            onSurface = Color(0xFFECE9E2),
            onSurfaceVariant = Color(0xFFA7AEB9)
        ),
        content = content
    )
}

@Composable
fun BestCutApp(vm: EditorViewModel = viewModel()) {
    BestCutTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BackHandler(enabled = vm.phase == Phase.Review || vm.phase == Phase.Done) {
                if (vm.phase == Phase.Done) vm.backToReview() else vm.backToStart()
            }
            Box(Modifier.fillMaxSize().systemBarsPadding()) {
                when (vm.phase) {
                    Phase.Pick -> PickScreen(vm)
                    Phase.Analyzing -> ProgressScreen(
                        "Finding your best moments", "Listening for the loud parts and watching for action.",
                        vm.analysisProgress, null
                    )
                    Phase.Review -> ReviewScreen(vm)
                    Phase.Exporting -> ProgressScreen(
                        "Exporting your video", "Keep the app open until it finishes.",
                        vm.exportProgress
                    ) { vm.cancelExport() }
                    Phase.Done -> DoneScreen(vm)
                }
            }
        }
    }
}

@Composable
fun PickScreen(vm: EditorViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) {
        vm.onPicked(it)
    }
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("BestCut", style = TextStyle(fontFamily = Poppins, fontSize = 48.sp, color = Coral))
        Spacer(Modifier.height(12.dp))
        Text(
            "Add your raw footage. BestCut finds the strongest moments, cuts them together and puts your title on top.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(36.dp))
        if (vm.uris.isEmpty()) {
            Button(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Choose videos") }
        } else {
            Text("${vm.uris.size} video${if (vm.uris.size == 1) "" else "s"} selected",
                style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { vm.analyze() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Find best moments")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            }, modifier = Modifier.fillMaxWidth()) { Text("Change videos") }
        }
        vm.error?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
fun ProgressScreen(title: String, hint: String, progress: Float, onCancel: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = TextStyle(fontFamily = Poppins, fontSize = 26.sp))
        Spacer(Modifier.height(8.dp))
        Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp))
        Spacer(Modifier.height(8.dp))
        Text("${(progress * 100).toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onCancel != null) {
            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
fun ReviewScreen(vm: EditorViewModel) {
    val kept = vm.moments.filter { it.keep }
    val totalMs = kept.sumOf { it.endMs - it.startMs }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(260.dp).padding(top = 8.dp), contentAlignment = Alignment.Center) {
            PreviewBox(vm)
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Length", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { s ->
                        FilterChip(selected = vm.targetSec == s, onClick = { vm.setTarget(s) }, label = { Text("${s}s") })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Format", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Aspect.values().forEach { a ->
                        FilterChip(selected = vm.aspect == a, onClick = { vm.aspect = a }, label = { Text(a.label) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Moments", style = MaterialTheme.typography.titleSmall)
            }
            items(vm.moments, key = { it.id }) { m -> MomentRow(vm, m) }
            item { TitleEditor(vm) }
            vm.error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        }
        Surface(tonalElevation = 3.dp) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = { vm.previewCut() }) { Text("Play cut") }
                Button(
                    onClick = { vm.export() },
                    enabled = kept.isNotEmpty(),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("Export ${fmt(totalMs)}") }
            }
        }
    }
}

@Composable
fun MomentRow(vm: EditorViewModel, m: Moment) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().clickable { vm.previewMoment(m) }
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Video ${m.clipIndex + 1}, ${fmt(m.startMs)} to ${fmt(m.endMs)}",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { m.score },
                    color = Mint,
                    modifier = Modifier.fillMaxWidth(0.7f).height(4.dp)
                )
            }
            Switch(checked = m.keep, onCheckedChange = { vm.toggle(m.id) })
        }
    }
}

@Composable
fun TitleEditor(vm: EditorViewModel) {
    Column {
        Spacer(Modifier.height(6.dp))
        Text("Title", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = vm.titleText,
            onValueChange = { vm.titleText = it },
            placeholder = { Text("Type a title for the opening shot") },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Fonts.all) { f ->
                FilterChip(
                    selected = vm.font == f,
                    onClick = { vm.font = f },
                    label = { Text(f.label, fontFamily = FontFamily(Font(f.res)), fontSize = 18.sp) }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TitleColors.forEach { c ->
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                        .border(
                            if (vm.colorInt == c) BorderStroke(3.dp, Coral) else BorderStroke(1.dp, Color(0x55FFFFFF)),
                            CircleShape
                        )
                        .clickable { vm.colorInt = c }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextPos.values().forEach { p ->
                FilterChip(selected = vm.pos == p, onClick = { vm.pos = p }, label = { Text(p.label) })
            }
            FilterChip(selected = vm.box, onClick = { vm.box = !vm.box }, label = { Text("Background") })
        }
    }
}

@Composable
fun PreviewBox(vm: EditorViewModel) {
    val context = LocalContext.current
    val exo = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { exo.release() } }
    LaunchedEffect(vm.previewTick) {
        if (vm.previewMoments.isNotEmpty()) {
            exo.setMediaItems(vm.previewMoments.map { it.toMediaItem() })
            exo.prepare()
            exo.play()
        }
    }
    val a = vm.aspect
    BoxWithConstraints(
        Modifier.aspectRatio(a.w.toFloat() / a.h.toFloat())
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    setPlayer(exo)
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (vm.titleText.isNotBlank()) {
            val base = if (maxWidth < maxHeight) maxWidth else maxHeight
            val size = with(LocalDensity.current) { (base * 0.085f * vm.font.scale).toSp() }
            Box(Modifier.fillMaxSize(), contentAlignment = BiasAlignment(0f, vm.pos.y * 2f - 1f)) {
                Text(
                    vm.titleText,
                    textAlign = TextAlign.Center,
                    color = Color(vm.colorInt),
                    fontSize = size,
                    fontFamily = FontFamily(Font(vm.font.res)),
                    style = TextStyle(
                        shadow = if (vm.box) null else Shadow(Color(0x99000000), Offset(0f, 4f), 8f)
                    ),
                    modifier = Modifier
                        .padding(horizontal = base * 0.08f)
                        .then(
                            if (vm.box) Modifier
                                .background(Color(0x8C000000), RoundedCornerShape(8.dp))
                                .padding(8.dp)
                            else Modifier
                        )
                )
            }
        }
    }
}

@Composable
fun DoneScreen(vm: EditorViewModel) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Saved", style = TextStyle(fontFamily = Poppins, fontSize = 34.sp, color = Mint))
        Spacer(Modifier.height(8.dp))
        Text("Your video is in Movies/BestCut and in your gallery.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        val uri = vm.resultUri
        Button(
            onClick = {
                if (uri != null) context.startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("Play video") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                if (uri != null) {
                    val send = Intent(Intent.ACTION_SEND).setType("video/mp4")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, "Share video"))
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Share") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { vm.backToReview() }, modifier = Modifier.fillMaxWidth()) { Text("Edit this cut again") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { vm.backToStart() }, modifier = Modifier.fillMaxWidth()) { Text("New project") }
    }
}
