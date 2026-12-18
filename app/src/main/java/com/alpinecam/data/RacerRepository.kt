package com.alpinecam.data

import androidx.room.withTransaction
import com.alpinecam.data.db.AlpineCamDatabase
import com.alpinecam.data.db.GroupEntity
import com.alpinecam.data.db.RacerEntity
import com.alpinecam.domain.CsvRacer
import com.alpinecam.domain.RacerCsv

data class CsvImportResult(val created: Int, val updated: Int, val badLines: List<Int>)

class RacerRepository(private val db: AlpineCamDatabase) {
    private val dao = db.racerDao()

    val racers = dao.observeAll()
    val groups = dao.observeGroups()
    val memberships = dao.observeMemberships()

    suspend fun saveRacer(racer: RacerEntity, groupIds: Set<Long>): Long = db.withTransaction {
        val id = if (racer.id == 0L) dao.insert(racer) else racer.id.also { dao.update(racer) }
        dao.setGroups(id, groupIds)
        id
    }

    suspend fun setArchived(racer: RacerEntity, archived: Boolean) =
        dao.update(racer.copy(archived = archived))

    suspend fun saveGroup(group: GroupEntity): Long =
        if (group.id == 0L) dao.insertGroup(group) else group.id.also { dao.updateGroup(group) }

    /** Tar bort en grupp om den är tom. Returnerar false om gruppen har åkare. */
    suspend fun deleteGroup(group: GroupEntity): Boolean = db.withTransaction {
        if (dao.memberCount(group.id) > 0) {
            false
        } else {
            dao.deleteGroup(group)
            true
        }
    }

    /** Aktiva åkare i en grupp, eller alla aktiva åkare om [groupId] är null. */
    suspend fun activeRacerIds(groupId: Long?): List<Long> {
        val active = dao.getActive()
        if (groupId == null) return active.map { it.id }
        val inGroup = dao.racerIdsInGroup(groupId).toSet()
        return active.filter { it.id in inGroup }.map { it.id }
    }

    /**
     * Importerar åkare från CSV. En åkare med samma förnamn, efternamn och klubb uppdateras
     * i stället för att skapas igen. Grupper som saknas skapas.
     */
    suspend fun importCsv(text: String): CsvImportResult {
        val parsed = RacerCsv.parse(text)
        var created = 0
        var updated = 0
        db.withTransaction {
            val groupsByName = dao.getGroups().associateBy { it.name.lowercase() }.toMutableMap()
            val existing = dao.getAll().associateBy { key(it.firstName, it.lastName, it.club) }
            val memberships = dao.getMemberships().groupBy({ it.racerId }, { it.groupId })
            for (row in parsed.racers) {
                val groupIds = row.groups.map { name ->
                    groupsByName[name.lowercase()]?.id ?: run {
                        val color = GROUP_COLORS[groupsByName.size % GROUP_COLORS.size]
                        val g = GroupEntity(name = name, club = row.club, color = color)
                        val id = dao.insertGroup(g)
                        groupsByName[name.lowercase()] = g.copy(id = id)
                        id
                    }
                }
                val match = existing[key(row.firstName, row.lastName, row.club)]
                if (match == null) {
                    val id = dao.insert(
                        RacerEntity(
                            firstName = row.firstName,
                            lastName = row.lastName,
                            club = row.club,
                            birthYear = row.birthYear,
                        )
                    )
                    dao.setGroups(id, groupIds.toSet())
                    created++
                } else {
                    dao.update(match.copy(birthYear = row.birthYear ?: match.birthYear))
                    dao.setGroups(match.id, (memberships[match.id].orEmpty() + groupIds).toSet())
                    updated++
                }
            }
        }
        return CsvImportResult(created, updated, parsed.badLines)
    }

    suspend fun exportCsv(): String {
        val groups = dao.getGroups().associateBy { it.id }
        val memberships = dao.getMemberships().groupBy({ it.racerId }, { it.groupId })
        val rows = dao.getAll().map { r ->
            CsvRacer(
                firstName = r.firstName,
                lastName = r.lastName,
                club = r.club,
                groups = memberships[r.id].orEmpty().mapNotNull { groups[it]?.name }.sorted(),
                birthYear = r.birthYear,
            )
        }
        return RacerCsv.write(rows)
    }

    private fun key(first: String, last: String, club: String) =
        listOf(first, last, club).joinToString("|") { it.trim().lowercase() }

    companion object {
        /** Färger med hög kontrast som syns i solljus. */
        val GROUP_COLORS = listOf(
            0xFFE53935.toInt(), // röd
            0xFF1E88E5.toInt(), // blå
            0xFF43A047.toInt(), // grön
            0xFFFDD835.toInt(), // gul
            0xFF8E24AA.toInt(), // lila
            0xFFFB8C00.toInt(), // orange
            0xFF00ACC1.toInt(), // turkos
            0xFF6D4C41.toInt(), // brun
        )
    }
}
