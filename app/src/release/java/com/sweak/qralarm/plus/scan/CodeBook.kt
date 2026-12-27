package com.sweak.qralarm.plus.scan

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import com.sweak.qralarm.core.domain.alarm.CodePolicy
import com.sweak.qralarm.core.domain.alarm.ScanSequence
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.routine.RoutineStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Also installed during Direct Boot, when the other Plus components are unavailable. */
class CodeInit : ContentProvider() {
    override fun onCreate(): Boolean {
        CodeBook.install(requireNotNull(context).applicationContext)
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}

@Serializable
data class SavedCode(val value: String, val name: String) {
    val label get() = name.ifBlank { "Código ···${value.takeLast(4)}" }
}

object CodeBook {
    fun install(context: Context) {
        val prefs = PlusPrefs(context)
        CodePolicy.retainSavedCodes = true
        CodePolicy.sequence = { alarm ->
            route(prefs, alarm.alarmId, alarm.assignedCode?.value, alarm.assignedCode?.name)
        }
    }

    /** If the original editor assigned another code, never demand the old chain. */
    fun home(prefs: PlusPrefs, id: Long, first: String?, name: String?): List<SavedCode> {
        if (first == null) return emptyList()
        val saved = prefs.chain(id)?.let { raw ->
            runCatching { Json.decodeFromString<List<SavedCode>>(raw) }.getOrNull()
        }
        return saved?.takeIf { it.firstOrNull()?.value == first }
            ?: listOf(SavedCode(first, name.orEmpty()))
    }

    fun route(prefs: PlusPrefs, id: Long, first: String?, name: String?): ScanSequence {
        if (prefs.travelling) {
            val code = prefs.travelCode?.takeIf { it.isNotBlank() }
            return ScanSequence(listOfNotNull(code), listOf(code?.let { "Escanea el código de viaje" }), travel = true)
        }
        val chain = home(prefs, id, first, name)
        return ScanSequence(chain.map { it.value }, chain.map { it.label })
    }

    suspend fun assign(context: Context, id: Long, chain: List<SavedCode>): Boolean {
        val prefs = PlusPrefs(context)
        if (prefs.isAlarmLocked() || prefs.travelling || chain.isEmpty() ||
            chain.distinctBy { it.value }.size != chain.size ||
            chain.any { it.value.isBlank() || BackupCode.matches(prefs, it.value) }) return false
        val alarm = Upstream.alarm(context, id) ?: return false
        if (alarm.isAlarmRunning) return false
        if ((!alarm.isUsingCode || alarm.assignedCode?.value != chain.first().value) &&
            !Upstream.setAlarmCode(context, id, chain.first().value)) return false
        prefs.setChain(id, if (chain.size > 1) Json.encodeToString(chain) else null)
        return true
    }

    /** Include pre-upgrade codes used outside of Room. The spare stays separate. */
    suspend fun list(context: Context): List<SavedCode> {
        val prefs = PlusPrefs(context)
        val old = RoutineKind.entries.flatMap { RoutineStore.load(prefs, it) }
            .map { SavedCode(it.code, it.title) } + listOfNotNull(
                prefs.missionWaterCode?.let { SavedCode(it, "Lavabo") },
                SavedCode(prefs.unlockCode, "Desbloqueo"),
                prefs.travelCode?.let { SavedCode(it, "Viaje") }
            )
        val stored = Upstream.savedCodes(context).map { (name, value) -> SavedCode(value, name.orEmpty()) }
        val known = stored.map { it.value }.toSet()
        val all = (stored + old).filter { it.value.isNotBlank() && it.value != prefs.backupCode }
            .distinctBy { it.value }
        for (code in all) if (code.value !in known) Upstream.rememberCode(context, code.value, code.name)
        return all.sortedBy { it.label.lowercase() }
    }
}
