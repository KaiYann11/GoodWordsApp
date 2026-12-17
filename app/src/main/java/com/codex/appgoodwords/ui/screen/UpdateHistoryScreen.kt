package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** 게시할 때 사용자에게 보일 변경 내용을 여기에 추가합니다. 서버 연결 없이도 읽을 수 있습니다. */
internal data class ReleaseNote(val version: String, val code: Int, val changes: List<String>)
internal val releaseNotes = listOf(
    ReleaseNote("1.43.1", 72, listOf("새 테마 '해': 설정 → 화면 → 색에서 고르면 앱 아이콘처럼 크림색 바탕에 해의 빨강으로 그립니다. 어둡게와 함께 고르면 해 진 뒤의 따뜻한 밤색이 됩니다. 처음에는 원래 파랑 그대로입니다.")),
    ReleaseNote("1.43.0", 71, listOf("적어 둔 원칙·금지·행복한 순간·목표를 정한 간격마다 하나씩 알림으로 다시 보여 주는 되새김 알림이 생겼습니다. 설정 → 알림 → 되새김 알림에서 켜고, 무엇을 보낼지·간격·시작과 끝 시각을 고릅니다(처음에는 꺼짐). 휴대폰이 잠겨 있을 때 온 알림은 \"원칙 하나를 되새길 때예요\"처럼 무엇인지만 말하고, 누르면 그 기록으로 갑니다.", "앱을 열 때의 장면이 바뀌었습니다: 새벽에 웃는 해가 언덕 너머로 떠올랐다 지고, 밤이 되며 별과 잠든 달이 떠오릅니다(약 2.5초, 누르면 바로 넘어갑니다).", "설정 → 알림의 \"잠금화면 알림 내용 공개\"를 끄면 이제 휴대폰 설정과 상관없이 잠겨 있을 때 온 글귀·루틴·한마디 알림에 글이 실리지 않습니다(전에는 휴대폰 기본 설정에서 글이 보였습니다).")),
    ReleaseNote("1.42.1", 70, listOf("앱 아이콘이 크림 바탕의 웃는 빨간 해로 바뀌었습니다. 처음 여는 장면은 청록 바탕의 따옴표 그대로입니다.")),
    ReleaseNote("1.42.0", 69, listOf("앱을 처음 열 때 청록 바탕에서 따옴표가 떠오르고 이름이 나타나는 장면이 보입니다. 읽는 동안 비던 하얀 화면이 없어졌습니다.", "한 번 인증하면 3분 동안 아무것도 누르지 않기 전까지(앱을 나가 있던 시간도 셈) 앱·일기·AI 창 어디서도 다시 묻지 않습니다. 일기를 화면 옮길 때마다 묻던 것이 없어졌습니다. 앱을 완전히 닫았다 열면 다시 묻습니다.")),
    ReleaseNote("1.41.0", 68, listOf("AI에게 말하기가 멘토 답도 줍니다. 고민·지침을 적으면 [멘토 답 받기]가 뜨고, 누르면 원칙·금지와 최근 7일 기록(이상향·목표·롤모델과 일기 본문은 AI 돌아보기 스위치를 켰을 때만)을 보고 잘하고 있는 것·보완할 것·다음 방향을 말해 줍니다.", "멘토가 권한 다음 한 걸음은 확인한 뒤 할 일·루틴으로 담을 수 있고, 같은 창에서 이어 물을 수 있습니다. 대화는 폰에만 둡니다.")),
    ReleaseNote("1.40.1", 67, listOf("보안: 원문 링크는 http·https 주소만 엽니다. 다른 꼴의 주소(market:// 같은)는 누를 수 없고 글자로만 보입니다.")),
    ReleaseNote("1.40.0", 66, listOf("아이디어와 공부 노트에도 '글귀로'가 생겼습니다. 노트의 문장을 골라 새 글귀로 담고, 노트는 그대로 남아 이은 줄로 이어집니다.", "열리지 않는 사진 칸에 까닭이 적힙니다: 원본 없음·서버 닿지 않음·서버 연결 필요 등. 눌러서 크게 보면 무엇을 하면 되는지 나옵니다.", "일기를 고칠 때 붙인 사진이 한 장씩 보이고, 열리지 않는 사진을 눌러 다른 사진으로 바꾸거나 ×로 뺄 수 있습니다.", "설정 → 서버·동기화 → 사진 점검: 붙여 둔 사진·영상·소리를 모두 열어 보고, 열리지 않는 것을 까닭별로 보여 줍니다. 줄을 누르면 그 기록으로 갑니다.")),
    ReleaseNote("1.39.1", 65, listOf("메모 상세의 '실천으로 옮기기'에 '글귀로'가 생겼습니다. 메모의 문장을 눌러 골라 새 글귀로 담습니다. 메모는 그대로 남고, 새 글귀와 이은 줄로 이어집니다.")),
    ReleaseNote("1.39.0", 64, listOf("보관함의 '개념'이 '공부'로 바뀌었습니다. 공부한 것을 적고, 노트 안 '핵심 카드'에 물음·답 카드를 직접 적거나 AI로 뽑아 골라 담습니다.", "볼 날이 된 공부 카드가 홈 '오늘' 칸에 뜹니다. 답을 떠올린 뒤 답 보기 → 알았다/헷갈렸다. 알았다를 이어 누를수록 1·3·7·14·30일 간격으로 다시 옵니다.", "카드는 서버와 동기화됩니다(동기화 형식 32). 웹에서는 아직 카드를 보지 못합니다.")),
    ReleaseNote("1.38.0", 63, listOf("홈의 오늘의 글귀 아래에 그 글귀에 가장 최근 적은 메모가 날짜와 함께 한 줄로 보입니다.", "AI 돌아보기가 그 기간에 글귀에 적은 메모까지 읽습니다. 하루 돌아보기는 그날 적은 메모만 봅니다.")),
    ReleaseNote("1.37.2", 62, listOf("일기에 붙인 영상을 누르면 화면 가득 틀어 줍니다.", "어느 화면에서든 자판이 올라오면 화면이 자판 위로 비켜, 길게 쓰는 줄이 자판에 가리지 않습니다.", "AI에게 말하기·알림·동기화로 바뀐 기분과 루틴 체크가 위젯에 바로 보입니다(전에는 30분까지 늦었습니다).")),
    ReleaseNote("1.37.1", 61, listOf("설정 → AI에서 이미 고른 공급자를 다시 눌러도 골라 둔 모델이 그대로 남습니다.", "서버에 올라간 영상을 보관함 상세에서 바로 틀 수 있습니다. 열지 못하면 까닭을 한 줄로 알려 줍니다.")),
    ReleaseNote("1.37.0", 60, listOf("새 위젯 '지금 기분': 홈 화면에서 이모지를 누르면 앱을 열지 않고 기분을 찍습니다. 오늘 마지막 기분도 보입니다.", "기분 지도 맨 위에 기분 달력이 생겼습니다. 칸마다 그날 가장 많이 찍은 기분이 보이고, 아래에서 고른 기분이 있었던 날은 테두리로 짚습니다.", "올해 돌아보기: 한 해 동안 읽은 글귀·루틴·책·걸음·기분·행복한 순간을 숫자로 모았습니다. 12월·1월에는 홈 돌아보기 칸 맨 위에 뜹니다. 설정 → AI에서 켜면 AI가 한 해 편지를 써 줍니다(처음에는 꺼짐).")),
    ReleaseNote("1.36.1", 59, listOf("주기적으로 바뀌는 위젯·알림 글귀와 '다음 글귀'가 오늘 아직 읽지 않은 글귀부터 보여 줍니다. 오늘 모두 읽었으면 예전처럼 오래 안 본 글귀부터 돌아옵니다.")),
    ReleaseNote("1.36.0", 58, listOf("모든 기록에서 이어진 기록을 봅니다: 보관함·목표 상세와 루틴 기록 보기 아래, 일기(펼친 일기)·할 일(🔗)·책 카드의 단추. 잇기·풀기·관계도로 보기도 그 자리에서 합니다.", "보관함 → 행복 → 기분 지도: 행복한 순간이나 기분 하나를 고르면 그런 날 평소보다 자주 한 것과 덜 한 것, 그날 순간의 좋아하는 것을 보여 줍니다.", "설정 → AI에서 '기분 지도를 AI에게 묻기'를 켜면 기분 지도를 AI에게 짧게 물어볼 수 있습니다(처음에는 꺼짐).", "웹에 '지도' 탭이 생겼습니다: 기분 지도와 관계도를 봅니다(보기만).")),
    ReleaseNote("1.35.0", 57, listOf("설정 → AI에서 생각 깊이(effort)를 고를 수 있습니다: 기본·낮게·보통·높게·더 높게·최대. 돌아보기·한마디·AI에게 말하기 등 모든 AI 요청에 쓰입니다.", "루틴 탭의 '하지 않을 일'이 '금지'로 이름이 바뀌었습니다(웹도 같음). 적어 둔 기록은 그대로입니다.")),
    ReleaseNote("1.34.0", 56, listOf("할 일이 루틴 탭의 둘째 칸으로 옮겨 갔습니다. 아래쪽 바는 홈·보관함·루틴·목표·일기 다섯 칸입니다. 할 일 알람을 누르면 그 할 일이 열립니다.", "설정 → 화면에서 밝게·어둡게·시스템 따라가기를 고를 수 있습니다.", "글귀마다 더 자주·덜 자주·그만 보기를 정할 수 있습니다(홈 글귀의 ⋯, 보관함 글귀 상세). 그만 본 글귀도 보관함에는 남습니다.", "AI가 권한 글귀가 이미 보관함에 있으면 담기 대신 '이미 보관함에 있음 ✓'이 표시됩니다.")),
    ReleaseNote("1.33.8", 55, listOf("관계도를 열면 전체 기록의 연결을 한 화면에서 볼 수 있습니다. 확대·이동·전체 맞춤을 지원합니다.", "종류별 색상과 필터, 연결 강조를 추가하고 목록을 종류별로 묶어 연결 개수를 표시합니다.")),
    ReleaseNote("1.33.7", 54, listOf("오늘의 한마디가 보관한 글귀나 이전 AI 발언을 오늘 읽은 독서로 오인하지 않도록 독서 기록의 근거를 구분했습니다.")),
    ReleaseNote("1.33.6", 53, listOf("설정의 앱 업데이트에서 버전별 업데이트 이력을 볼 수 있습니다.", "현재 설치 버전을 표시하며, 인터넷 연결 없이도 업데이트 노트를 읽을 수 있습니다.")),
    ReleaseNote("1.33.5", 52, listOf("보관함과 행복 상세에서 연결된 기록을 관계도로 볼 수 있습니다.", "직접 연결과 이름 언급을 구분하고, 주변 기록으로 이동하거나 원문을 열 수 있습니다.")),
    ReleaseNote("1.33.4", 51, listOf("아이디어에서 읽음 버튼·배지·필터를 제거했습니다. 아이디어는 최신 기록부터 보여 줍니다.")),
    ReleaseNote("1.33.3", 50, listOf("임시저장소의 글을 직접 분류할 때 책을 골라 독후감에 추가할 수 있습니다.", "원문은 메모로 보존하고 책과 연결합니다.")),
    ReleaseNote("1.33.2", 49, listOf("루틴과 글귀를 연달아 체크하면 되돌리기 안내가 마지막으로 누른 항목으로 즉시 바뀝니다.")),
    ReleaseNote("1.33.1", 48, listOf("독후감을 쓸 때 키보드가 글 입력 영역을 가리던 문제를 수정했습니다.")),
    ReleaseNote("1.33.0", 47, listOf("책에 연결된 글귀 목록을 보고 각 글귀를 열어 수정할 수 있습니다."))
)

@Composable
internal fun UpdateHistoryDialog(currentVersionName: String, currentVersionCode: Int, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("업데이트 이력", style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = onDismiss) { Text("닫기") }
                }
                Text("현재 설치 버전 $currentVersionName ($currentVersionCode)", style = MaterialTheme.typography.bodyMedium)
                Text("1.33.0부터의 변경 내용을 제공합니다. 이 앱에 포함된 이력은 오프라인에서도 볼 수 있습니다.",
                    modifier = Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f).testTag("update_history_list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(releaseNotes, key = { it.code }) { note ->
                        Card(Modifier.fillMaxWidth().testTag("release_${note.code}")) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${note.version} (${note.code})", style = MaterialTheme.typography.titleMedium)
                                if (note.code == currentVersionCode) Text("현재 설치됨", color = MaterialTheme.colorScheme.primary)
                                note.changes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                }
            }
        }
    }
}
