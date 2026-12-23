package com.alpinecam.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.alpinecam.domain.ClipStatus
import com.alpinecam.domain.ClipType
import com.alpinecam.domain.Discipline
import com.alpinecam.domain.SessionStatus
import java.time.LocalDate

@Entity(tableName = "racers", indices = [Index(value = ["sslkId"], unique = true)])
data class RacerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val firstName: String,
    val lastName: String,
    val club: String,
    val birthYear: Int? = null,
    val archived: Boolean = false,
    /** Åkarens id i SSLK Pass. Null för lokala åkare. SSLK-åkare ändras bara i SSLK Pass (SP-03). */
    val sslkId: String? = null,
)

val RacerEntity.fromSslk: Boolean get() = sslkId != null

val RacerEntity.fullName: String get() = "$firstName $lastName".trim()

/** "Efternamn, Förnamn" för listor. Utan efternamn (eller förnamn) visas bara det namn som finns. */
val RacerEntity.listName: String get() = listOf(lastName, firstName).filter { it.isNotBlank() }.joinToString(", ")

@Entity(tableName = "ski_groups")
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val club: String,
    /** ARGB-färg för snabb igenkänning. */
    val color: Int,
)

@Entity(
    tableName = "racer_groups",
    primaryKeys = ["racerId", "groupId"],
    foreignKeys = [
        ForeignKey(entity = RacerEntity::class, parentColumns = ["id"], childColumns = ["racerId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("groupId")],
)
data class RacerGroupCrossRef(
    val racerId: Long,
    val groupId: Long,
)

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val location: String = "",
    val discipline: Discipline = Discipline.FREE,
    val note: String = "",
    val status: SessionStatus = SessionStatus.PLANNED,
    /** Kopplat pass i SSLK Pass (SP-04). */
    val sslkSessionId: String? = null,
    /** Rubrik på det kopplade SSLK-passet, för visning. */
    val sslkSessionTitle: String? = null,
    /** Starttid "HH:MM" från SSLK Pass. Null för pass som skapats i appen. */
    val startTime: String? = null,
    /** Passet hämtades från SSLK Pass (SP-09) och följer ändringar där tills det används. */
    @ColumnInfo(defaultValue = "0") val sslkImported: Boolean = false,
    /** Tränaren har ändrat deltagarna i ett hämtat pass. Synken rör dem då inte längre (SP-10). */
    @ColumnInfo(defaultValue = "0") val participantsEdited: Boolean = false,
)

/** Datum och plats styrs av SSLK Pass så länge ett hämtat pass bara är planerat. */
val SessionEntity.managedBySslk: Boolean get() = sslkImported && status == SessionStatus.PLANNED

@Entity(
    tableName = "participants",
    primaryKeys = ["sessionId", "racerId"],
    foreignKeys = [
        ForeignKey(entity = SessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = RacerEntity::class, parentColumns = ["id"], childColumns = ["racerId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("racerId")],
)
data class ParticipantEntity(
    val sessionId: Long,
    val racerId: Long,
    val startOrder: Int,
)

@Entity(
    tableName = "clips",
    foreignKeys = [
        ForeignKey(entity = SessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = RacerEntity::class, parentColumns = ["id"], childColumns = ["racerId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("sessionId"), Index("racerId"), Index("status")],
)
data class ClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val racerId: Long?,
    val type: ClipType,
    /** Epoch-millisekunder när inspelningen startade. */
    val startedAt: Long,
    val durationMs: Long = 0,
    /** MediaStore-URI. Null tills filen är klar. */
    val uri: String? = null,
    /** Filnamn med ändelse, som det skrevs till MediaStore. */
    val fileName: String,
    /** MediaStore RELATIVE_PATH, t.ex. `Movies/AlpineCam/2026-12-18_Are_SL/`. */
    val relativePath: String,
    val runNumber: Int? = null,
    val note: String = "",
    val status: ClipStatus = ClipStatus.RECORDING,
    /** YouTube-videons id när klippet är uppladdat. */
    val youtubeId: String? = null,
    /** Adress till en påbörjad återupptagbar uppladdning till YouTube. */
    val youtubeUploadUri: String? = null,
    /** Filmens id i SSLK Pass när klippet är publicerat där (SP-05). */
    val sslkVideoId: String? = null,
    /** Klippet har ändrats (ny åkare eller länk) efter publiceringen och filmen behöver uppdateras (SP-08). */
    @ColumnInfo(defaultValue = "0") val sslkNeedsUpdate: Boolean = false,
)

/** En åkaranalys av ett klipp: text, en stillbild med ritningar, eller båda. Ett klipp kan ha flera. */
@Entity(
    tableName = "analyses",
    foreignKeys = [
        ForeignKey(entity = ClipEntity::class, parentColumns = ["id"], childColumns = ["clipId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("clipId")],
)
data class AnalysisEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val clipId: Long,
    /** Epoch-millisekunder. */
    val createdAt: Long,
    val text: String,
    /** Bilden som visas, med ritningarna inbrända. Filnamn i appens mapp för analysbilder. */
    val imageFile: String? = null,
    /** Samma stillbild utan ritningar, för redigering. Null för analyser från databasversion 5. */
    val baseImageFile: String? = null,
    /** Ritningarna, se [com.alpinecam.domain.DrawingCodec]. */
    @ColumnInfo(defaultValue = "") val drawings: String = "",
    /** Beskärningen av stillbilden, se [com.alpinecam.domain.DrawingCodec]. Tom för hela bilden. */
    @ColumnInfo(defaultValue = "") val crop: String = "",
    /** Var i filmen stillbilden togs. Null för foton och ren text. */
    val positionMs: Long? = null,
    /** Analysens id i SSLK Pass när den är publicerad där (SP-13). */
    val sslkId: String? = null,
    /** Fingeravtryck av det som skickades senast, se [com.alpinecam.domain.SslkAnalysis]. */
    val sslkSent: String? = null,
) {
    /** Analysens filer. Utan ritningar är det samma fil två gånger. */
    val files: Set<String> get() = setOfNotNull(imageFile, baseImageFile)
}

/** En publicerad analys som har raderats i appen men ännu inte i SSLK Pass (SP-14). */
@Entity(tableName = "sslk_deletions")
data class SslkDeletionEntity(
    @PrimaryKey val sslkId: String,
    /** Passet i appen, så att det syns där att något återstår att publicera. */
    val sessionId: Long,
)

/** Ett pass med antal klipp och deltagare, för passlistan. */
data class SessionWithCounts(
    @Embedded val session: SessionEntity,
    @ColumnInfo(name = "clipCount") val clipCount: Int,
    @ColumnInfo(name = "participantCount") val participantCount: Int,
)

/** En deltagare med åkarens uppgifter, i startordning. */
data class ParticipantRacer(
    @Embedded val racer: RacerEntity,
    @ColumnInfo(name = "startOrder") val startOrder: Int,
)
