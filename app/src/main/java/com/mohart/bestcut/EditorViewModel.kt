package com.mohart.bestcut

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@UnstableApi
class EditorViewModel(app: Application) : AndroidViewModel(app) {
    var phase by mutableStateOf(Phase.Pick); private set
    var uris by mutableStateOf<List<Uri>>(emptyList()); private set
    var analysisProgress by mutableFloatStateOf(0f); private set
    var moments by mutableStateOf<List<Moment>>(emptyList()); private set
    var exportProgress by mutableFloatStateOf(0f); private set
    var resultUri by mutableStateOf<Uri?>(null); private set
    var error by mutableStateOf<String?>(null)

    var targetSec by mutableIntStateOf(30); private set
    var aspect by mutableStateOf(Aspect.Vertical)
    var titleText by mutableStateOf("")
    var font by mutableStateOf(Fonts.all[0])
    var colorInt by mutableIntStateOf(TitleColors[0])
    var pos by mutableStateOf(TextPos.Bottom)
    var box by mutableStateOf(false)

    var previewMoments by mutableStateOf<List<Moment>>(emptyList()); private set
    var previewTick by mutableIntStateOf(0); private set

    private var analysis: Analysis? = null
    private var exporter: Exporter? = null
    private var progressJob: Job? = null

    fun onPicked(list: List<Uri>) {
        if (list.isNotEmpty()) { uris = list; error = null }
    }

    fun analyze() {
        if (uris.isEmpty()) return
        error = null
        phase = Phase.Analyzing
        analysisProgress = 0f
        viewModelScope.launch {
            try {
                val a = MomentFinder.analyze(getApplication(), uris) { analysisProgress = it }
                analysis = a
                moments = MomentFinder.pick(a, targetSec * 1000L)
                if (moments.isEmpty()) {
                    error = "No readable video found. Try other files."
                    phase = Phase.Pick
                } else {
                    phase = Phase.Review
                    previewCut()
                }
            } catch (e: Exception) {
                error = e.message ?: "Analysis failed"
                phase = Phase.Pick
            }
        }
    }

    fun setTarget(sec: Int) {
        targetSec = sec
        val a = analysis ?: return
        moments = MomentFinder.pick(a, sec * 1000L)
        previewCut()
    }

    fun toggle(id: Int) {
        moments = moments.map { if (it.id == id) it.copy(keep = !it.keep) else it }
    }

    fun previewMoment(m: Moment) {
        previewMoments = listOf(m); previewTick++
    }

    fun previewCut() {
        previewMoments = moments.filter { it.keep }; previewTick++
    }

    fun export() {
        val keep = moments.filter { it.keep }
        if (keep.isEmpty()) return
        error = null
        phase = Phase.Exporting
        exportProgress = 0f
        val ctx = getApplication<Application>()
        val out = File(ctx.cacheDir, "export_${System.currentTimeMillis()}.mp4")
        val ex = Exporter(ctx)
        exporter = ex
        val style = TitleStyle(titleText.trim(), font, colorInt, pos, box)
        try {
            ex.start(keep, aspect, style, out,
                onDone = {
                    progressJob?.cancel()
                    viewModelScope.launch {
                        val uri = withContext(Dispatchers.IO) {
                            Exporter.saveToGallery(ctx, out).also { out.delete() }
                        }
                        if (uri != null) { resultUri = uri; phase = Phase.Done }
                        else { error = "Could not save the video"; phase = Phase.Review }
                    }
                },
                onError = {
                    progressJob?.cancel()
                    error = it; phase = Phase.Review
                })
        } catch (e: Exception) {
            error = e.message ?: "Export failed"; phase = Phase.Review
            return
        }
        progressJob = viewModelScope.launch {
            while (isActive && phase == Phase.Exporting) {
                exportProgress = ex.progress()
                delay(300)
            }
        }
    }

    fun cancelExport() {
        progressJob?.cancel()
        exporter?.cancel()
        phase = Phase.Review
    }

    fun backToStart() {
        phase = Phase.Pick
        moments = emptyList()
        analysis = null
        uris = emptyList()
        resultUri = null
    }

    fun backToReview() { phase = Phase.Review }
}
