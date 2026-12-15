// 앱 업데이트 페이지의 스크립트. 화면은 이 서버의 스크립트 파일만 돌게 막아 두어(CSP, 보안 점검 2026-12-16)
// HTML 안에 직접 적은 스크립트는 돌지 않습니다. 그래서 따로 둡니다.
async function loadUpdate() {
  const version = document.querySelector('#version');
  const status = document.querySelector('#status');
  try {
    const response = await fetch('/update/latest.json', { cache: 'no-store' });
    if (!response.ok) throw new Error('업데이트 정보를 읽지 못했습니다.');
    const release = await response.json();
    if (!/^app-good-words-[a-zA-Z0-9._-]+\.apk$/.test(release.fileName)
        || !Number.isFinite(release.sizeBytes) || release.sizeBytes <= 0) {
      throw new Error('설치 파일 정보가 올바르지 않습니다.');
    }
    version.textContent = `버전 ${release.versionName}`;
    const date = new Date(release.publishedAt).toLocaleDateString('ko-KR');
    status.textContent = `${date} 게시 · ${(release.sizeBytes / 1024 / 1024).toFixed(1)} MB`;
    const download = document.querySelector('#download');
    download.href = `/update/${release.fileName}`;
    download.download = release.fileName;
    download.hidden = false;
  } catch {
    version.textContent = '업데이트를 확인할 수 없습니다';
    status.textContent = '서버에 설치 파일이 준비되어 있는지 확인한 뒤 페이지를 새로고침해 주세요.';
  }
}
loadUpdate();
