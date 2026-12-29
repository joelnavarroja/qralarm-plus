package com.sweak.qralarm.core.domain.alarm

/** One scanner session. A new dismissal attempt always starts at the first code. */
class ScanSequence(
    val values: List<String>,
    val labels: List<String?>,
    val travel: Boolean = false,
    index: Int = 0
) {
    var position = index.coerceIn(0, values.lastIndex.coerceAtLeast(0))
        private set
    val current get() = values.getOrNull(position)
    val title: String?
        get() {
            val label = labels.getOrNull(position)?.takeIf { it.isNotBlank() }
            return when {
                travel -> "Viaje · " + (label ?: "Escanea cualquier código")
                values.size > 1 -> "${position + 1} de ${values.size} · " + (label ?: "Escanea el código")
                else -> label
            }
        }

    enum class Result { WRONG, REPEATED, NEXT, COMPLETE }

    fun accept(value: String): Result {
        if (value.isBlank()) return Result.WRONG
        if (current != null && value != current) {
            return if (position > 0 && values[position - 1] == value) Result.REPEATED else Result.WRONG
        }
        if (position >= values.lastIndex) return Result.COMPLETE
        position++
        return Result.NEXT
    }
}

/** Optional extension installed by the Plus application at startup. */
object CodePolicy {
    var retainSavedCodes = false
    var legacyCodes: (Long, Code?) -> List<Code> = { _, _ -> emptyList() }
    var travelOverride: () -> ScanSequence? = { null }

    /** What the open scanner is asking for right now (null: no scanner open). */
    @Volatile
    var scanning: String? = null

    fun sequence(alarm: Alarm): ScanSequence {
        travelOverride()?.let { return it }
        val codes = alarm.requiredCodes
        return ScanSequence(codes.map { it.value }, codes.map {
            it.name?.takeIf(String::isNotBlank) ?: "Código ···" + it.value.takeLast(4)
        })
    }
}
