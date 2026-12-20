package com.alpinecam.domain

/** Disciplin för ett pass. [fileCode] används i mappnamn och får bara innehålla a–z, A–Z, 0–9. */
enum class Discipline(val fileCode: String) {
    SL("SL"),
    GS("GS"),
    SG("SG"),
    FREE("fri"),
    OTHER("ovrigt"),
}

enum class SessionStatus { PLANNED, ONGOING, FINISHED }

enum class ClipType { VIDEO, PHOTO }

/** RECORDING: raden finns men filen är inte klar. DONE: klar. MISSING: filen har tagits bort utanför appen. */
enum class ClipStatus { RECORDING, DONE, MISSING }
