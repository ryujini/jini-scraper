# 🕷️ 지니스크랩 (Jini Scraper) v1.2.1

**검색 링크부터 다운로드·동영상·뉴스·사진 주소까지 한 번에 모아 주는 안드로이드 앱입니다.**
정적(OkHttp + Jsoup)과 동적(WebView) 엔진을 상황에 맞게 써서, 자바스크립트로 그려지는 페이지까지 읽습니다.
광고·트래킹 리다이렉트는 걷어내고, 사람 확인(캡차) 화면에서는 스스로 멈춰 사용자가 직접 통과하게 합니다.

## v1.2.1 — 네이버 검색·1단계(검색 링크 내부까지 들어가기 OFF) 수정

- **네이버 자동 검색 차단 감지**: 네이버가 `검색 서비스 이용이 제한되었습니다`(`m_search_deny_notice`)
  화면을 내려주면 차단으로 알아보고, 자동 모드에서는 WebView 로 다시 시도합니다.
  WebView 에서도 같은 화면이면 조용히 0건으로 끝내지 않고 **사람 확인**으로 넘겨 이유를 보여 줍니다.
  모바일 User-Agent 로 막힐 때는 같은 주소를 데스크톱 Chrome UA 로 한 번 더 받아 실제 결과를 씁니다.
- **네이버 검색 주소 정리**: `pd=3&ds=&de=&docid=…` 같은 빈 파라미터를 빼고
  `where`·`query`·`sort`·`start` 만 남긴 짧은 주소를 씁니다.
- **네이버 뉴스 기사 링크가 결과로 잡힘**: `n.news.naver.com`·`news.naver.com` 을
  `.naver.com` 이라는 이유로 빼 버리던 규칙을 고쳤습니다(검색 탭·쇼핑·사전·홈만 제외).
- **1단계(검색 링크 내부까지 들어가기 OFF) 0건 수정**: 검색 결과 링크를 대기열에 넣었다가
  깊이 초과로 건너뛰면서 결과가 비던 문제를 고쳐, 1단계에서도 검색 결과 링크와 건수가 바로 잡힙니다.
- **멈춘 것처럼 보이던 진행 표시 수정**: 페이지 로딩 20초·검색 더보기 전체 25초(최대 5회,
  목표 건수 도달 시 즉시 중단)로 줄이고, `대상 페이지를 불러오는 중 → 검색 결과를 확인하는 중 ·
  N개 → 더보기 N/5 · N개`처럼 단계와 찾은 링크 수를 실시간으로 보여 줍니다.
- **구글 차단 즉시 알림**: `/sorry/`·`consent.google.` 화면으로 넘어가면 기다리지 않고 바로
  사람 확인으로 넘깁니다.

## v1.2.0 — 통합 웹 스크랩 엔진 개선

- **검색 결과 더보기**: '더보기·결과 더보기·다음'을 자동으로 찾아 **최대 10회** 누르고,
  누를 때마다 실제 결과 링크가 늘었는지 확인합니다. 결과가 두 번 연속 늘지 않으면 바로 멈춥니다.
  버튼이 없으면 스크롤로 지연 로딩을 시도합니다.
- **일반 페이지도 기다립니다**: `onPageFinished` 만으로 끝내지 않고 문서 상태(readyState)·DOM 크기·
  글자 수·남은 사진·링크 수를 보며 **최대 20초**까지 안정될 때까지 기다리고, 스크롤해 지연 로딩
  콘텐츠를 불러옵니다. 같은 출처(same-origin) iframe 안의 글·링크·미디어도 함께 봅니다.
- **본문·메타 수집**: 제목, description, 본문(머리말·꼬리말·메뉴·광고·script·style·noscript 제외),
  작성자, 게시일, h1~h3, canonical 을 함께 뽑습니다.
- **사진·동영상·파일 확장**: `srcset`·`picture`·`data-src`·`data-original`·`og:image`·CSS
  `background-image` 까지 사진으로 모으고, `poster`·`og:video`·iframe 임베드는 동영상 정보로 남깁니다.
  PDF·문서·압축은 **Content-Type 까지 확인**해(확장자가 없어도) 다운로드로 분류합니다.
- **URL 정규화·광고 구분**: 조각·기본 포트·추적 파라미터만 지우고 콘텐츠 파라미터는 유지하며,
  끝 슬래시를 통일합니다. 광고는 호스트·경로·파라미터를 **단어 단위**로 보고, 광고 슬롯 안의 링크는
  DOM 문맥으로 걸러 `download`·`adapter`·`shadow` 같은 정상 주소를 잘못 빼지 않습니다.
- **SQLite 페이지 저장**: 페이지마다 `url, title, description, content, images, videos, files, links,
  parentUrl, depth, domain, status, collectedAt` 을 `jini_scraper_pages.db` 에 쌓고,
  같은 URL 은 새 행 없이 새 사진·파일·링크만 병합합니다. (기존 `last_result.json` 화면 저장은 그대로)
- **단계별 통계**: 검색 결과 수·방문한 페이지·내용을 뽑은 페이지·링크·중복·실패·광고 제외 수를
  결과 화면과 logcat 에 남깁니다.
- 기본 상한: `MAX_DEPTH=5`, `MAX_URL_COUNT=500`, `MAX_SEARCH_MORE=5`, `MAX_PAGE_WAIT=20초`,
  `MAX_LOAD_WAIT=20초`, `MAX_SEARCH_WAIT=25초`,
  같은 도메인 최소 요청 간격 1.2초.

- 패키지: `com.jinisoft.jiniscraper`
- 버전: **1.2.1** (`versionCode 5`)
- 최소 지원: Android 8.0 (API 26) / 대상: API 34
- 서명: 지니 앱 공용 키 `CN=Jini Apps`
  (`SHA-256 4ef694473149b386435b47247aa2804ccde50bcc74dabdaf4bc033cebff7af2a`)

## 무엇을 할 수 있나

### 검색 대상
- **Google 검색**, **네이버 뉴스 검색**, **직접 URL**(게시판·자료실·검색 페이지 등)
- 직접 입력한 주소는 주소 콤보에 자동 저장되고, 콤보에서 골라 쓰거나 지울 수 있습니다.
- 키워드 문법: **공백 = 모두 포함(교집합)**, **쉼표(,) = 하나라도 포함(합집합)**
  - `에임드바이오 보호예수` → 두 단어가 모두 있는 링크
  - `에임드바이오, 현대무벡스` → 둘 중 하나라도 있는 링크 (그룹마다 따로 검색해 합칩니다)

### 저장과 개인정보
- **해당 검색 결과는 서버에 저장하지 않습니다.** 마지막 결과는 이 기기 안 파일(`filesDir/last_result.json`)에만 남고, 앱을 다시 열면 그대로 보입니다.
- 직접 입력해 조회한 주소는 주소 콤보에 최근 30개까지 기기에만 저장되고, 콤보에서 골라 쓰거나 지울 수 있습니다.
- 설정의 **외부 인터넷 연결 허용**(기본 켜짐)을 끄면 스크랩·검색·업데이트·내부 뷰어·다운로드가 모두 멈추고, 저장된 결과 보기·테마 변경·주소 목록 관리만 됩니다.
- 설정에서 **기본(라이트)/다크** 테마를 바로 바꿀 수 있습니다.

### 검색 조건
- **탐색 깊이**: 1~5단계 (기본 2단계). 1단계는 현재 페이지의 링크만, 2단계부터 그 링크 안으로 들어갑니다.
- **추출 종류**: 전체 / 다운로드 링크 / 동영상 링크 / 뉴스 링크 / 사진 링크 / 기타 링크
- **목표 추출 건수**: 도달하면 남은 페이지를 살펴보지 않고 바로 끝냅니다(0 또는 빈칸 = 제한 없음).
- **페이지 처리 방식**: 자동(정적 우선 → 필요 시 동적) / 정적 / 동적
- **검색 링크 내부까지 들어가기** 옵션과 한 번에 살펴볼 검색 링크 수(10·20·30·50)
- **검색 결과 더보기**는 자동으로 최대 5회까지 누르고, 실제 결과가 늘었는지 확인합니다(목표 건수 도달 시 즉시 중단)

### 수집하는 링크
- **다운로드**: `.pdf`, `.zip`, `.rar`, `.7z`, `.apk`, `.exe`, `.dmg`, `.iso`, `.tar.gz`, `.hwp`, `.docx`, `.xlsx` 등
  파일 확장자, `a[download]`, `/download/`, `getfile`, `?file=` 같은 다운로드 경로
- **동영상**: `.mp4`, `.m3u8`, `.webm`, `.mkv`, `.avi`, `.mov`, `.mpd` 와 `<video>`·`<source>` 링크,
  유튜브·비메오·데일리모션·네이버TV의 실제 재생 주소. `<iframe>` 은 주소가 재생 주소일 때만 동영상입니다
  (지도·위젯·채널 페이지를 동영상으로 잘못 세지 않습니다)
- **기타**: 위 어디에도 해당하지 않는 페이지 안의 일반 링크(게시판 글·공지·외부 사이트 등).
  한 페이지에서 찾은 링크를 버리지 않고 모두 보여 줍니다.
- **사진**: `.jpg`, `.jpeg`, `.png`, `.webp`, `.gif`, `.bmp`, `.svg`, `.avif` 와 `<img>`·`<picture>`·`srcset`,
  이미지 CDN(i.imgur.com, pstatic.net, t1.daumcdn.net, cloudinary 등). 1x1 추적 픽셀·아이콘·배지·배너는 제외
- **뉴스**: `n.news.naver.com/mnews/article/...`, `news.naver.com/main/read.naver`, 주요 언론사·경제지의
  기사 주소(`/news/`, `/article/`, `/view/`, 날짜·기사 번호 패턴)
- **광고·트래킹 제외**: `doubleclick.net`, `googlesyndication.com`, `googleadservices.com`,
  `adservice.google.*`, `taboola`, `outbrain`, `criteo`, `adnxs`, `popads`, `propellerads` 등
  도메인과 `aclk`, `pagead`, `/ads/`, `adurl=` 같은 경로·파라미터
- **리다이렉트 풀기**: 구글 `/url?q=`, 페이스북 `l.php?u=`, 덕덕고 `uddg=`, 빙 `u=a1...` → 실제 주소로 정리

### 화면
- **결과 콤보**: 전체 / 다운로드 링크 / 동영상 링크 / 뉴스 링크 / 사진 링크 / 기타 링크 — 고르면 목록이 바로 걸러집니다.
- **진행 중 실시간 결과**: 스크랩이 도는 동안에도 지금까지 모은 링크가 목록에 쌓입니다.
- **내장 WebView**: 목록의 링크를 누르면 외부 브라우저로 나가지 않고 앱 안에서 엽니다.
  (닫기·뒤로·새로고침·외부 열기·URL 복사, 파일 링크는 다운로드 관리자로)
- **복사/공유**: 링크별 복사, 전체 링크 복사, 결과 텍스트 공유

### 사람 확인(차단) 대응
- 캡차, Cloudflare "Just a moment", 403/429 차단, 구글 "unusual traffic" 화면을 알아채면 **그 자리에서 멈춥니다.**
- 상태바 알림과 화면 배너로 알려 주고, 내장 WebView에서 사용자가 직접 확인을 마친 뒤
  **`확인 완료 · 이어서 진행`** 을 누르면 **멈췄던 지점부터** 이어서 스크랩합니다(쿠키 유지).
- **`건너뛰기`** 로 그 페이지만 넘길 수도 있습니다.
- 캡차를 자동으로 풀지 않습니다. 판별·대기·사용자 확인 흐름만 제공합니다.

### 백그라운드
- 스크랩은 포그라운드 서비스(`dataSync`)와 `WakeLock`으로 돌아서, 앱을 내리거나 화면이 꺼져도 계속됩니다.
- 상태바 알림에 진행 단계·수집 개수가 실시간 표시되고, 알림에서 **중지/건너뛰기**가 됩니다.
- 끝나면 진행 알림을 지우고 **`지니스크랩 완료`** 알림을 새 ID로 남깁니다
  (`다운로드 N건 · 동영상 M건 수집 완료`, 누르면 결과 화면).
- 페이지 사이에는 사람처럼 **0.8~2.0초 랜덤 대기**를 두고, WebView와 같은 User-Agent·쿠키를 씁니다.

### 업데이트
- 설정에서 현재 버전(`v1.0.0`)을 보고 **최신 버전 확인**을 누르면
  `https://api.github.com/repos/ryujini/jini-scraper/releases/latest` 와 비교합니다.
- 새 버전이 있으면 APK를 받아 `FileProvider` + `REQUEST_INSTALL_PACKAGES`로 바로 설치 화면을 엽니다.

## 권한

| 권한 | 쓰임 |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | 페이지를 받아 오기 |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS` | 백그라운드 스크랩과 진행 알림 |
| `WAKE_LOCK` | 화면이 꺼져도 작업 유지 |
| `REQUEST_INSTALL_PACKAGES` | 앱 안에서 새 버전 설치 |
| `WRITE_EXTERNAL_STORAGE` (API 28 이하) | 내장 WebView에서 받은 파일 저장 |

## 쓰는 법

1. 대상을 고릅니다(Google / 네이버 / 직접 URL).
2. 키워드(또는 주소)를 넣습니다. 여러 단어는 공백, 여러 후보는 쉼표로 구분합니다.
3. 탐색 깊이·추출 종류·목표 건수를 정합니다.
4. **스크랩 시작** — 진행 상황은 화면과 알림에 동시에 보입니다.
5. 결과 콤보로 종류를 골라 보고, 링크를 눌러 앱 안에서 확인합니다.

## 빌드

```sh
export JAVA_HOME=/path/to/jdk17
./gradlew testDebugUnitTest    # 단위 테스트
./gradlew lintDebug            # lint
./gradlew assembleRelease      # 릴리스 APK
```

서명 키를 환경변수로 넘기면 그 키로 서명합니다(없으면 debug 키).

```sh
export SIGNING_KEY_FILE=/path/to/jini-apps-release.p12
export SIGNING_STORE_PASS=...
export SIGNING_ALIAS=jini-release
export SIGNING_KEY_PASS=...
./gradlew assembleRelease
```

릴리스 APK를 공용 키로 다시 서명하고 지문을 확인하는 절차:

```sh
BT=$ANDROID_HOME/build-tools/34.0.0
$BT/zipalign -p -f 4 app-release.apk aligned.apk
$BT/apksigner sign --ks jini-apps-release.p12 --ks-key-alias jini-release \
  --ks-pass "pass:$PASS" --key-pass "pass:$PASS" \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out jini-scraper-v1.0.0.apk aligned.apk
$BT/apksigner verify --print-certs jini-scraper-v1.0.0.apk
```

## 구조

```
app/src/main/java/com/jinisoft/jiniscraper/
  core/      모델·URL 도구·광고 필터·HTML 파서·다운로드/동영상/뉴스/사진 판별·BFS 진행자
  net/       정적 엔진 (OkHttp, WebView와 같은 UA·쿠키)
  web/       동적 엔진 (WebView + JS 추출), 다운로드 관리자 연결
  scraper/   앱 전역 실행기와 상태 기계 (화면·서비스가 같은 StateFlow를 봄)
  service/   포그라운드 서비스와 알림
  update/    최신 버전 확인·APK 다운로드·설치
  ui/        Compose 화면 (입력, 결과, 내장 웹뷰, 설정)
app/src/test/java/...   단위 테스트 218개
```

## 주의

이 앱은 **범용 스크래핑 도구**입니다. 특정 불법 복제·저작권 침해 사이트를 위한 기능이나 프리셋은 없습니다.
사이트의 이용 규칙과 저작권을 지켜 사용해 주세요. 차단을 우회하는 기능(캡차 자동 해결 등)은 넣지 않았습니다.
