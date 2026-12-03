# 🕷️ 지니스크랩 (Jini Scraper) v1.3.0 — 1fichier 주소 추출

**주소와 검색어만 넣으면, 게시글의 접힌 다운로드 영역까지 열어 `1fichier.com` 최종 주소만 모아 주는 안드로이드 앱입니다.**

- 패키지: `com.jinisoft.jiniscraper`
- 버전: **1.3.0** (`versionCode 6`)
- 최소 지원: Android 8.0 (API 26) / 대상: API 34
- 서명: 지니 앱 공용 키 `CN=Jini Apps`
  (`SHA-256 4ef694473149b386435b47247aa2804ccde50bcc74dabdaf4bc033cebff7af2a`)

## 무엇을 하나

1. **주소 + 검색어 → 목록**
   - 주소 기본값 `https://dlpsgame.com/`, 검색어 기본값 `God of war` (테스트용으로 미리 채워 둠)
   - 두 값이 같이 있으면 사이트 검색 주소 `https://dlpsgame.com/?s=God+of+war` 로 목록을 받습니다.
   - `{query}` 자리표시자를 쓰는 주소는 그 자리에 검색어를 넣고, 경로가 있는 주소는 사이트 루트에서 검색합니다.
   - **스크랩이 끝나도 입력란은 지우지 않습니다** — 조건을 바꿔 다시 돌릴 수 있습니다.
2. **글 목록 → 상세 페이지**
   - 목록에서 글 제목과 상세 주소를 먼저 뽑습니다(`h2.post-title.entry-title > a` 등).
   - 상세 페이지의 **`Link Download` 접힌 영역(`div.secure-data[data-payload]`)** 안에 Base64 로 숨은 HTML 을 풀어 그 안의 링크까지 읽습니다.
3. **1fichier 최종 주소**
   - 본문·접힌 영역의 `1fichier.com` 링크를 표준형(`https://1fichier.com/?<id>`)으로 정리합니다(제휴 `&af=` 제거).
   - `downloadgameps3.net/archives/…`, `filecrypt.cc/Container/…` 같은 **경유 페이지는 최대 2단계까지** 따라가 최종 1fichier 주소를 찾습니다.
   - 광고·배너·가이드/도구(`guide-download-game`)·SNS·이미지 링크는 따라가지 않습니다.
4. **사람 확인(캡차·Cloudflare)**
   - 경유 페이지가 Cloudflare 확인 화면이면 그 항목만 **`확인 필요`** 로 표시하고 다음 항목으로 계속 갑니다(무한 대기 없음).
   - 항목의 **`열어서 확인`** 을 누르면 내장 브라우저에서 직접 통과할 수 있고, 같은 쿠키로 **`다시 추출`** 하면 이어집니다.

## 실시간·백그라운드

- 항목 하나가 확인될 때마다 **바로바로** 화면에 쌓입니다(모아 두었다가 한 번에 보여 주지 않음).
- 포그라운드 서비스(`dataSync`) + `WakeLock` 으로 앱을 나가거나 화면이 꺼져도 계속 돌고,
  상태바 알림에 `확인 n/m · 1fichier k개` 가 실시간 표시되며 알림에서 **중지**할 수 있습니다.
- 끝나면 진행 알림을 지우고 완료 알림을 남깁니다(누르면 결과 화면).

## 저장·설정

- 마지막 결과는 기기 안 파일(`filesDir/fichier_last.json`)에만 남고, 앱을 다시 열면 그대로 보입니다.
- **외부 인터넷 연결 허용**(기본 켜짐)을 끄면 추출·업데이트·내장 브라우저가 모두 멈춥니다.
- 기본/다크 테마 전환, 앱 시작 시 조용한 자동 업데이트 확인(새 버전이면 앱 안에서 바로 설치).

## 화면

- 주소·검색어 입력, **1fichier 주소 추출 시작 / 추출 중지**
- 진행 카드: `확인 n/m · 1fichier k개 · 지금 확인 중인 글`
- 항목 카드: 상태(대기·확인 중·n개·없음·확인 필요·실패), 찾은 주소별 **복사·열기**, 상세 페이지 열기
- **전체 복사 / 공유** — 모은 1fichier 주소를 줄 단위로

## 구조

```
app/src/main/java/com/jinisoft/jiniscraper/
  fichier/   1fichier 추출 엔진
             FichierSearchUrl   주소+검색어 → 검색 주소
             ListPageParser     목록에서 글 제목·상세 주소
             SecurePayload      Base64 접힌 영역 풀기
             DetailExtractor    상세·경유 페이지에서 1fichier·경유 링크 추출
             FichierCoordinator 항목별 진행·스트리밍
             FichierCenter      앱 전역 실행기(StateFlow)
             FichierAndroidSource 정적(OkHttp)·동적(WebView) 연결
  net/       정적 엔진 (OkHttp, 같은 UA·쿠키·Referer)
  web/       동적 엔진 (WebView 렌더링)
  service/   포그라운드 서비스와 알림
  data/      설정·결과 저장
  update/    최신 버전 확인·APK 다운로드·설치
  ui/        Compose 화면(추출 화면·내장 브라우저·설정)
app/src/test/java/...   단위 테스트 261개
```

## 빌드

```sh
./gradlew testDebugUnitTest    # 단위 테스트
./gradlew lintDebug            # lint
./gradlew assembleRelease      # 릴리스 APK
SIGNING_KEY_FILE=/path/to/jini-apps-release.p12 SIGNING_STORE_PASS=... \
  SIGNING_ALIAS=jini-release SIGNING_KEY_PASS=... ./gradlew assembleRelease
```

## 주의

- 이 앱은 사용자가 입력한 주소의 페이지를 읽어 링크만 모읍니다. 캡차를 자동으로 풀지 않습니다.
- Cloudflare 확인이 뜨는 경유 페이지(`downloadgameps3.net` 등)는 기기 브라우저에서 한 번 통과해야 열립니다.
- 사이트의 이용 규칙과 저작권을 지켜 사용해 주세요.
