package com.alpinecam.domain

/** Det som behövs för att räkna åknummer för ett klipp. */
data class RunClip(
    val id: Long,
    val racerId: Long?,
    val type: ClipType,
    val startedAt: Long,
)

object RunNumbers {
    /**
     * Räknar åknummer per åkare i ett pass. Varje video är ett åk, i tidsordning från 1.
     * En stillbild får numret på det senaste åket som startade före bilden (eller 1 om inget finns),
     * så att en bild tagen under ett åk hamnar på det åket. Klipp utan åkare får null.
     */
    fun assign(clips: List<RunClip>): Map<Long, Int?> {
        val result = HashMap<Long, Int?>()
        clips.filter { it.racerId == null }.forEach { result[it.id] = null }
        clips.filter { it.racerId != null }
            .groupBy { it.racerId }
            .values
            .forEach { racerClips ->
                var run = 0
                racerClips
                    .sortedWith(compareBy<RunClip> { it.startedAt }.thenBy { it.type != ClipType.VIDEO }.thenBy { it.id })
                    .forEach { clip ->
                        if (clip.type == ClipType.VIDEO) {
                            run += 1
                            result[clip.id] = run
                        } else {
                            result[clip.id] = maxOf(run, 1)
                        }
                    }
            }
        return result
    }
}
