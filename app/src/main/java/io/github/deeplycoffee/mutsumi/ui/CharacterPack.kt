package io.github.deeplycoffee.mutsumi.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.util.zip.CRC32
import java.util.zip.ZipFile

internal class ExtraArt(
    val daily: List<Painting> = emptyList(),
    val stage: List<Painting> = emptyList(),
    val files: Map<Int,String> = emptyMap()
)

// Negative image IDs belong to the pack. Positive ones override existing pose slots.
internal object CharacterPack {
    var active by mutableStateOf(ExtraArt())
        private set
    private var archive: File? = null
    private val cover = Regex("""(daily|stage)_([1-9][0-9]{3})_([\p{L}\p{N}]{1,12})\.(jpg|png|webp)""")
    private val pose = Regex("""(mutsumi|mortis)_([0-7])\.(png|webp)""")

    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        synchronized(this@CharacterPack) {
            if (archive == null) {
                val file = File(context.noBackupFilesDir,"characters.zip")
                if (file.exists()) runCatching { active = index(file,false) }
                archive = file
            }
        }
    }

    @Synchronized fun install(context: Context, input: InputStream?) {
        val file = File(context.noBackupFilesDir,"characters.zip")
        if (input == null) {
            Files.deleteIfExists(file.toPath())
            active = ExtraArt()
            return
        }
        val temp = File(file.parentFile,"characters.tmp")
        try {
            temp.outputStream().use { out ->
                val buf = ByteArray(16384)
                var left = 32 * 1024 * 1024
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    left -= n
                    require(left >= 0)
                    out.write(buf,0,n)
                }
            }
            val next = index(temp,true)
            Files.move(temp.toPath(),file.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
            archive = file
            active = next
        } finally { temp.delete() }
    }

    internal fun index(file: File, verify: Boolean): ExtraArt = ZipFile(file).use { zip ->
        require(zip.size() in 1..128)
        val daily = mutableListOf<Painting>()
        val stage = mutableListOf<Painting>()
        val files = mutableMapOf<Int,String>()
        var total = 0L
        for (entry in zip.entries()) {
            val name = entry.name
            total += entry.size
            require(entry.size in 1..2097152L && total <= 50331648L)
            val match = cover.matchEntire(name)
            val id = if (match != null) {
                val (theme,key,title) = match.destructured
                val image = -key.toInt() - if (theme == "stage") 10000 else 0
                (if (theme == "stage") stage else daily).add(Painting(key.toInt(),title,image))
                image
            } else {
                val (theme,slot) = requireNotNull(pose.matchEntire(name)).destructured
                Pose.entries[slot.toInt()].image(theme == "mortis")
            }
            require(files.put(id,name) == null)
            if (verify) {
                val bytes = ByteArray(entry.size.toInt())
                zip.getInputStream(entry).use {
                    java.io.DataInputStream(it).readFully(bytes)
                    require(it.read() == -1 && CRC32().apply { update(bytes) }.value == entry.crc)
                }
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                require(opts.outMimeType in setOf("image/jpeg","image/png","image/webp"))
                if (id < 0) require(opts.outWidth in 320..2048 && opts.outHeight in 180..minOf(1366,opts.outWidth))
                else require(opts.outWidth in 32..512 && opts.outHeight in 32..512 && opts.outMimeType != "image/jpeg")
                opts.inJustDecodeBounds = false
                opts.inSampleSize = 4
                requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)).recycle()
            }
        }
        ExtraArt(daily.sortedBy { it.key },stage.sortedBy { it.key },files)
    }

    @Synchronized fun decode(id: Int, sample: Int = 1): android.graphics.Bitmap? {
        val name = active.files[id] ?: return null
        return runCatching {
            ZipFile(requireNotNull(archive)).use { zip ->
                zip.getInputStream(zip.getEntry(name)).use {
                    BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize = sample })
                }
            }
        }.getOrNull()
    }
}

@Composable
internal fun PackControls() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val art = CharacterPack.active
    fun replace(uri: android.net.Uri?) {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (uri == null) CharacterPack.install(context,null)
                    else requireNotNull(context.contentResolver.openInputStream(uri)).use { CharacterPack.install(context,it) }
                }
                error = false
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) replace(uri)
    }
    val count = art.daily.size + art.stage.size
    Text("角色资源包",style = MaterialTheme.typography.titleMedium)
    Text(when {
        busy -> "正在校验…"
        error -> "更新失败，请检查 ZIP 文件与图片格式。"
        art.files.isEmpty() -> "可从本机添加封面或替换动作 · ZIP ≤ 32 MB"
        else -> "额外封面 $count 幅 · 自定动作 ${art.files.size-count} 个"
    },style = MaterialTheme.typography.bodyMedium)
    Row {
        TextButton({ picker.launch(arrayOf("application/zip","application/x-zip-compressed")) },enabled = !busy) {
            Text(if (art.files.isEmpty()) "导入资源包" else "替换资源包")
        }
        if (art.files.isNotEmpty()) TextButton({ replace(null) },enabled = !busy) { Text("仅用内置") }
    }
}
