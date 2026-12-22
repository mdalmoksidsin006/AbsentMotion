package app.absentmotion.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.absentmotion.R
import app.absentmotion.library.Backup
import app.absentmotion.library.MediaAccess
import app.absentmotion.library.ProjectStore
import app.absentmotion.platform.ActivityResultContracts
import app.absentmotion.platform.Context
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Log
import app.absentmotion.platform.Toast
import app.absentmotion.platform.Uri
import app.absentmotion.platform.rememberLauncherForActivityResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun rememberPresetLoader(onLoaded: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val count = try {
                withContext(Dispatchers.IO) { loadPresets(context, uri) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AMPresets", "cannot load presets", e)
                -1
            } finally {
                busy = false
            }
            Toast.makeText(context, if (count < 0) context.getString(R.string.presets_load_failed) else context.getString(R.string.presets_loaded, count.toString()), Toast.LENGTH_SHORT).show()
            if (count > 0) { onLoaded() }
        }
    }
    return { picker.launch(arrayOf("*/*")) }
}

private fun loadPresets(context: Context, uri: Uri): Int {
    val file = File.createTempFile("presets-", ".load", context.cacheDir)
    try {
        (context.contentResolver.openInputStream(uri) ?: return -1).use { input -> file.outputStream().use { input.copyTo(it) } }
        if (!Backup.isBackup(file)) return if (runCatching { app.absentmotion.library.addPresetBundle(context, file) }.isSuccess) 1 else -1
        val external = context.getExternalFilesDir(null)
        return Backup.restorePresets(ProjectStore(context), context.filesDir, file, MediaAccess.forPhone(context.filesDir, external))
    } finally {
        file.delete()
    }
}

