package com.codex.appgoodwords.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 공부 노트에서 뽑은 핵심 카드 한 장(사용자가 정함, 2026-12-11 — "개념에 공부한 것을 적고 핵심을 뽑아 카드로 만들어 표출").
 *
 * **읽는 카드가 아니라 떠올리는 카드입니다.** 앞면은 [question]만 보이고, 눌러야 [answer]가 보입니다. 답을 본 뒤
 * "알았다/헷갈렸다"를 누르면 다음에 볼 날이 정해집니다([StudyCards.review]). 글귀처럼 읽고 끄덕이면 아는 느낌만 남습니다.
 *
 * 노트(보관함 "공부" 칸, [ContentType.CONCEPT])는 [noteSyncId]로 가리킵니다. 숫자 id는 기기마다 따로 늘어 동기화하면
 * 엉뚱한 노트를 가리킵니다. 상자와 다음 볼 날도 함께 동기화합니다 — 휴대폰을 바꿔도 어디까지 외웠는지가 남습니다.
 */
@Entity(
    tableName = "study_cards",
    indices = [
        Index(value = ["syncId"], unique = true),
        Index(value = ["noteSyncId"])
    ]
)
data class StudyCardEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncId: String = SyncIdentity.newId(),
    val updatedAt: Long = System.currentTimeMillis(),
    val noteSyncId: String,
    val question: String,
    val answer: String,
    /** 상자. 0은 아직 한 번도 안 본 새 카드, 1~[StudyCards.MAX_BOX]는 알았다를 이어 누른 만큼입니다. */
    val box: Int = 0,
    /** 다음에 볼 날(`yyyy-MM-dd`). 새 카드는 비어 있고, 오늘 볼 차례에 듭니다. */
    val dueDate: String = "",
    /** 알았다/헷갈렸다를 누른 횟수. 하루에 새로 들일 카드 수를 셀 때 씁니다. */
    val reviewCount: Int = 0,
    /** 마지막으로 알았다/헷갈렸다를 누른 때. 0이면 아직 안 봤습니다. */
    val lastReviewedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
