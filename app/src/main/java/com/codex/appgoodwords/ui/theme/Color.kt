package com.codex.appgoodwords.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 앱의 색.
 *
 * **바탕은 거의 흰색, 카드는 완전한 흰색입니다.** 그래야 카드가 떠 보이고, 그림자를 옅게 줘도
 * 경계가 읽힙니다. 회색 바탕에 회색 카드를 얹으면 선을 굵게 그어야 나뉘고, 선이 굵어지면
 * 화면이 빽빽해 보입니다.
 *
 * **짙은 파랑 하나가 주인공입니다.** 누를 수 있는 것과 지금 중요한 숫자에만 씁니다. 색을 여기저기
 * 쓰면 어디를 봐야 할지 알 수 없어져서, 화면이 화려해질수록 오히려 밋밋해 보입니다.
 * 나머지 색은 걸음마다 다른 표시로만 씁니다([StepPalette]).
 */

/** 누를 수 있는 것과 지금 중요한 숫자. */
val Indigo = Color(0xFF3B5BFF)
val IndigoDeep = Color(0xFF2440C7)
val IndigoSoft = Color(0xFFE8ECFF)

/** 글자. 완전한 검정 대신 남색을 섞어 화면이 덜 딱딱해 보이게 합니다. */
val Ink = Color(0xFF16181D)
val InkMuted = Color(0xFF6B7180)
val InkFaint = Color(0xFF9AA0AE)

/** 바탕과 카드. */
val Canvas = Color(0xFFF7F8FA)
val Surface = Color(0xFFFFFFFF)
val SurfaceSunken = Color(0xFFF0F1F5)
val Hairline = Color(0xFFE8EAEF)

/** 잘한 일·끝낸 일. */
val Mint = Color(0xFF00B894)
val MintSoft = Color(0xFFDFF7F1)

/** 눈길을 끌어야 하는 것(이정표·이어 온 날). */
val Amber = Color(0xFFFF9F1C)
val AmberSoft = Color(0xFFFFF1DC)

/** 지우기처럼 되돌릴 수 없는 것. */
val Rose = Color(0xFFF2545B)
val RoseSoft = Color(0xFFFFE7E8)

/** 책·독서. */
val Violet = Color(0xFF8B5CF6)
val VioletSoft = Color(0xFFF0E9FF)

/** 걷기. 바깥과 하늘 빛입니다. */
val Sky = Color(0xFF0EA5E9)
val SkySoft = Color(0xFFE0F4FD)

// 예전 이름들. 아직 이 이름을 쓰는 화면이 남아 있어 한동안 둡니다.
val MidnightBlue = Ink
val OceanBlue = Indigo
val CoralOrange = Rose
val SunGlow = Amber
val MintGlow = Mint
val CloudWhite = Canvas
val CardWhite = Surface
val PanelBlue = IndigoSoft
val PanelCoral = RoseSoft
val PanelYellow = AmberSoft
val SoftInk = Ink
val SoftSlate = InkMuted

/**
 * 어두운 화면의 색(사용자가 정함, 2026-12-09 — 설정 → 화면에서 시스템 따라가기·밝게·어둡게).
 *
 * 밝은 화면의 짜임을 그대로 옮깁니다 — 바탕보다 카드가 한 단 밝아 떠 보이고, 글자는 순백 대신 옅은 회백색입니다
 * (검은 바탕에 흰 글자는 번져 보입니다). 걸음마다의 색(Mint·Amber…)은 어두운 바탕에서도 읽혀 그대로 쓰고,
 * 옅은 바탕(…Soft)만 어두운 쪽 짝을 둡니다. 파랑은 어두운 바탕에서 글자로 읽히도록 한 단 밝힙니다.
 */
val IndigoNight = Color(0xFF8199FF)
val IndigoNightDeep = Color(0xFFD5DCFF)
val IndigoSoftNight = Color(0xFF242C55)

val InkNight = Color(0xFFE8EAF0)
val InkMutedNight = Color(0xFFA4AAB8)
val InkFaintNight = Color(0xFF6F7584)

val CanvasNight = Color(0xFF101216)
val SurfaceNight = Color(0xFF1A1D23)
val SurfaceSunkenNight = Color(0xFF242830)
val HairlineNight = Color(0xFF2E333C)

val MintSoftNight = Color(0xFF123B34)
val AmberSoftNight = Color(0xFF413016)
val RoseNight = Color(0xFFFF6E75)
val RoseSoftNight = Color(0xFF47232A)
val VioletSoftNight = Color(0xFF2F2552)
val SkySoftNight = Color(0xFF103448)

/**
 * 해 테마의 색(사용자가 정함, 2026-12-17). 런처 아이콘 — 크림 바탕(`#FFF3E2`)에 웃는 빨간 해(`#E8483A`) — 에서 왔습니다.
 *
 * 짜임은 기본 테마와 같습니다 — 바탕보다 카드가 한 단 밝고, 누를 수 있는 것에만 빨강을 씁니다. 다만:
 * - 단추의 빨강은 아이콘보다 한 단 짙게 둡니다. 아이콘 빨강에 흰 글자는 대비가 3.9라 작은 글자가 흐립니다(이 색은 5.0).
 *   빛·테두리처럼 글자가 얹히지 않는 곳에는 아이콘 빨강 그대로([SunIconRed])를 씁니다.
 * - 글자와 회색도 따뜻하게(갈색 쪽으로) 섞습니다. 크림 바탕에 푸른 회색 글자는 떠 보입니다.
 * - 지우기 색은 빨강과 헷갈리지 않게 자주 쪽 붉은색으로 옮깁니다.
 */
val SunRed = Color(0xFFC8402C)
val SunRedDeep = Color(0xFF7E2416)
val SunSoft = Color(0xFFFFE4DA)
val SunIconRed = Color(0xFFE8483A)

val SunInk = Color(0xFF2A1F1A)
val SunInkMuted = Color(0xFF7D6B60)
val SunInkFaint = Color(0xFFAE9C90)

val SunCanvas = Color(0xFFFFF8F0)
val SunSurface = Color(0xFFFFFDF9)
val SunSurfaceSunken = Color(0xFFF8EDE2)
val SunHairline = Color(0xFFF0E1D2)

val SunError = Color(0xFFB0234F)
val SunErrorSoft = Color(0xFFFCE4EC)

/** 해 테마의 어두운 화면 — 해가 진 뒤의 따뜻한 밤색. 빨강은 어두운 바탕에서 읽히도록 주홍 쪽으로 밝힙니다. */
val SunRedNight = Color(0xFFFF8F70)
val SunRedNightDeep = Color(0xFFFFDBD0)
val SunSoftNight = Color(0xFF4D2419)

val SunInkNight = Color(0xFFF3E9E2)
val SunInkMutedNight = Color(0xFFBFAEA3)
val SunInkFaintNight = Color(0xFF85756B)

val SunCanvasNight = Color(0xFF17110E)
val SunSurfaceNight = Color(0xFF211915)
val SunSurfaceSunkenNight = Color(0xFF2C221D)
val SunHairlineNight = Color(0xFF3A2E27)

val SunErrorNight = Color(0xFFFF7AA2)
val SunErrorSoftNight = Color(0xFF4A1F2E)

/** 해 테마의 일기 걸음 색. 글귀 걸음이 해의 빨강이 되어, 장미색 일기와 헷갈리지 않게 분홍으로 옮깁니다(기분 색과 같은 분홍). */
val Pink = Color(0xFFEC4899)
val PinkSoft = Color(0xFFFCE7F3)
val PinkSoftNight = Color(0xFF4A1F36)
