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
