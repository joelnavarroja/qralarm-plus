package com.sweak.qralarm.plus.mind

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Serves the moments' photos to the camera app that takes them. */
class MomentsFileProvider : FileProvider()

/** Something done, kept with how it felt: a line, a feeling and, if wanted, a photo. */
@Serializable
data class Moment(
    val id: String = UUID.randomUUID().toString(),
    val at: Long,
    /** goal, morning, night, day, creed. */
    val kind: String,
    val title: String,
    val note: String = "",
    val feeling: String = "",
    /** File name in the app's moments folder, or "". */
    val photo: String = ""
)

/** The moments diary, on the phone only (photos in the app's private folder). */
object Moments {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val FEELINGS = listOf("🔥" to "Imparable", "💪" to "Fuerte", "😌" to "En paz", "🙌" to "Agradecido", "😤" to "Me costó")

    fun load(prefs: PlusPrefs): List<Moment> =
        prefs.momentsJson?.let { runCatching { json.decodeFromString<List<Moment>>(it) }.getOrNull() }.orEmpty()

    fun add(prefs: PlusPrefs, moment: Moment) {
        prefs.momentsJson = json.encodeToString(load(prefs) + moment)
    }

    fun delete(context: Context, prefs: PlusPrefs, moment: Moment) {
        if (moment.photo.isNotBlank()) runCatching { photoFile(context, moment.photo).delete() }
        prefs.momentsJson = json.encodeToString(load(prefs).filter { it.id != moment.id })
    }

    fun photoFile(context: Context, name: String): File =
        File(File(context.filesDir, "moments").apply { mkdirs() }, name)

    fun photoUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.moments", file)
}
