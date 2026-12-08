<p align="center"><img src="docs/images/icon.svg" width="120" alt="DeskTerm 아이콘"></p>

# DeskTerm

**휴대폰과 삼성 DeX에서 PuTTY처럼 쓰는 무료 Android SSH 터미널.**
마우스로 끌면 복사, 오른쪽 클릭이면 붙여넣기, 터치에서는 편집 모드로 골라 복사합니다. 광고·데이터 수집 없음.

> 1.1.0 부터 이름이 **DeXTerm → DeskTerm** 으로 바뀌었습니다(DeX 는 삼성전자의 상표라서). 저장소 주소(`hulbo/DeskTerm`, 옛 주소로 들어와도 자동으로 넘어옴)와 패키지 이름(`kr.hulbo.deskterm`)도 바뀌어서, 1.0.x(DeXTerm)과는 **다른 앱으로 설치**됩니다. 저장한 호스트·키는 옮겨지지 않으니 새로 등록한 뒤 이전 DeXTerm 은 지우세요.

앱 스토어의 SSH 앱들은 유료이거나, 복사·붙여넣기가 막혀 있거나, 붙여넣으려면 여러 번 눌러야 했습니다.
DeskTerm 은 윈도우의 PuTTY 를 쓰던 그대로 **주소 하나 넣고 접속하고, 마우스로 긁으면 복사, 오른쪽 클릭이면 붙여넣기**가 되도록 만들었습니다.
휴대폰 터치에서는 **편집 모드**로 화면 내용을 일반 텍스트처럼 골라 복사하고, 보낼 명령을 고친 뒤 터미널로 보낼 수 있습니다.

| 터미널 | 편집 모드 (복사·붙여넣기) |
|---|---|
| ![터미널](docs/images/terminal.png) | ![편집 모드](docs/images/edit-mode.png) |

- 내려받기 → **[최신 릴리스의 APK](https://github.com/hulbo/DeskTerm/releases/latest)**
- 설치 방법 → **[docs/INSTALL.md](docs/INSTALL.md)**
- 휴대폰 · 덱스에서 기능 하나씩 확인하기 → **[docs/TESTING.md](docs/TESTING.md)**
- 스토어에 올리기 → **[갤럭시 스토어](docs/GALAXY_STORE.md)** · **[Google Play](docs/PLAY_STORE.md)** · 개인정보처리방침 → **[docs/PRIVACY.md](docs/PRIVACY.md)**
- 요구 사항: Android 8.0(API 26) 이상. 삼성 덱스, 갤럭시 탭, 폴더블, 크롬북, 일반 휴대폰 모두 지원

---

## 주요 기능

### 복사 · 붙여넣기 (가장 신경 쓴 부분)

| 상황 | 복사 | 붙여넣기 |
|---|---|---|
| **덱스 / 마우스** | 왼쪽 버튼으로 끌면 바로 클립보드에 복사(PuTTY 와 같음). 두 번 클릭은 단어, 세 번 클릭은 줄 | **오른쪽 클릭**(PuTTY 와 같음), 가운데 버튼 |
| **물리 키보드** | `Ctrl+Shift+C`, `Ctrl+Insert` | `Ctrl+Shift+V`, `Shift+Insert` |
| **터치** | **길게 눌러 진동이 오면 떼지 말고 끌기** → 놓는 순간 복사. 또는 길게 누르기/두 번 탭 → 손잡이로 범위 조절 | **두 손가락으로 톡**(PuTTY 의 오른쪽 클릭과 같음), 특수키 줄의 [붙여넣기], 선택 메뉴의 [붙여넣기], 넓은 화면(태블릿·덱스)에서는 툴바의 📋 버튼 |
| **편집 모드** | 화면 전체가 일반 텍스트로 열림 → 안드로이드 기본 선택(손잡이, 전체 선택, 공유) | 입력란에 붙여넣고 **고친 뒤** [보내기] |

- 선택은 윈도우 터미널·PuTTY 처럼 시작 글자부터 끝 글자까지 여러 줄에 걸쳐 이어집니다. 손가락으로 그냥 끌면 스크롤이고, 길게 누른 뒤 끌어야 선택입니다.
- [선택하면 바로 복사] 설정(기본 켜짐)을 끄면 마우스·터치 모두 선택만 하고, 복사는 메뉴나 `Ctrl+Shift+C` 로 합니다. 두 손가락 탭을 붙여넣기 대신 메뉴로 바꾸려면 설정의 [마우스 오른쪽 클릭 · 두 손가락 탭] 을 바꾸세요.
- 줄바꿈으로 잘린 긴 줄은 복사할 때 한 줄로 이어 붙이고, 줄 끝 빈칸은 버립니다. 한글처럼 두 칸짜리 글자도 깨지지 않습니다.
- 여러 줄을 붙여넣을 때는 bracketed paste 를 써서 vim·셸이 한 번에 받습니다(설정에서 붙여넣기 전 확인 창을 켤 수 있음).
- 서버 프로그램(tmux, vim 등)이 OSC 52 로 보낸 내용도 안드로이드 클립보드에 들어갑니다(설정에서 끌 수 있음).
- vim·htop·mc 처럼 마우스를 쓰는 프로그램 안에서는 클릭이 서버로 갑니다. 이때 **Shift 를 누른 채 끌면** 선택·복사가 됩니다.

### 편집 모드

툴바의 ✏️ 버튼, 선택 메뉴의 [편집 모드], 또는 `Ctrl+Shift+E` 로 엽니다.

- **위쪽**: 스크롤백을 포함한 터미널 내용 전체가 일반 텍스트로 열립니다. 안드로이드 기본 텍스트 선택을 그대로 쓰므로 손잡이로 범위를 조절하고, 복사, 공유, 전체 선택을 할 수 있습니다. 두 손가락으로 벌리거나 [가−]/[가+] 로 글자 크기를 바꿀 수 있습니다.
  - 선택 메뉴의 **[입력란에 넣기]**: 고른 내용을 아래 입력란에 옮깁니다. 이전 명령을 고쳐서 다시 실행할 때 편합니다.
  - 선택 메뉴의 **[터미널로 보내기]**: 고른 내용을 Enter 없이 바로 터미널에 입력합니다(PuTTY 의 오른쪽 클릭과 같음).
  - **[전체 복사]**: 화면 내용 전체를 한 번에 복사합니다.
- **아래쪽**: 여러 줄 입력란입니다. 붙여넣거나 직접 쓰고, 고친 다음 **[보내기]**(또는 `Ctrl+Enter`)로 터미널에 보냅니다. [끝에 Enter] 를 켜 두면 보낸 뒤 바로 실행됩니다.
- 터미널에서 일부를 선택한 채로 편집 모드를 열면 그 부분이 미리 선택된 상태로 열립니다.
- 뒤로 가기, `Esc`, [닫기] 로 닫습니다.

### 글자 크기

- 툴바의 **[A−] / [A+]** 버튼
- 두 손가락으로 벌리기/오므리기(핀치)
- `Ctrl+Shift+=` / `Ctrl+Shift+-`, `Ctrl+Shift+0`(기본 14로), `Ctrl+마우스 휠`
- 설정 화면의 슬라이더(6 ~ 40)

바꾸면 화면 가운데에 `글자 크기 17 (82×37)` 처럼 크기와 줄·칸 수가 잠깐 보이고, 서버에도 새 창 크기가 바로 전달됩니다.
TTF/OTF 글꼴 파일을 불러와 쓸 수 있습니다. 한글을 많이 보면 **[D2Coding](https://github.com/naver/d2codingfont)** 처럼 한글 폭이 정확히 두 칸인 고정폭 글꼴을 추천합니다.

### 접속

- **빠른 접속**: PuTTY 처럼 `user@host:port` 만 넣고 [접속]. 사용자명을 빼면 터미널 안에서 `login as:` 로 묻고, 비밀번호도 터미널 안에서 묻습니다.
- **처음 보는 서버**는 PuTTY 처럼 터미널에 호스트 키 종류와 지문을 보여 주고 `(y/n)` 으로 묻습니다(한글 자판 상태의 `ㅛ` 도 y 로 받음). 저장된 키와 달라지면 빨간 경고를 띄웁니다(중간자 공격 방지).
- **저장된 호스트**: 이름, 주소, 포트, 사용자, 비밀번호 저장(선택), SSH 키, 문자셋(UTF-8 / EUC-KR / CP949 등), TERM 종류, 접속 후 자동 실행 명령, keepalive, 압축, 포트 포워딩(`L 8080:localhost:80`, `R 9000:localhost:3000`). 메뉴에서 연결, 새 창에서 연결, 편집, 복제, 삭제를 할 수 있습니다.
- **SSH 키**: 앱에서 Ed25519 / RSA 3072 / RSA 4096 / ECDSA 키 생성. 파일이나 붙여넣기로 OpenSSH·PEM·PuTTY(.ppk) 개인키를 가져올 수 있고, 암호가 걸린 키도 됩니다.
  [서버 등록 명령 복사] 를 누르면 `~/.ssh/authorized_keys` 에 공개키를 넣는 명령이 복사되므로, 비밀번호로 한 번 접속해 붙여넣기만 하면 됩니다.
- **`ssh://` 링크**: 브라우저나 메모 앱의 `ssh://user@host:22` 링크를 누르면 바로 접속합니다.
- 비밀번호와 개인키는 **안드로이드 키스토어** 의 AES-GCM 키로 암호화해 저장합니다. 키가 기기 밖으로 나오지 않으므로 앱 데이터만 복사해서는 풀 수 없습니다. 앱 백업(allowBackup)은 꺼져 있습니다.

### 터미널

- xterm 호환: 16색, 256색, 트루컬러, 굵게, 기울임, 밑줄, 반전, 취소선, 대체 화면(vim, less, htop), 스크롤 영역, 마우스 리포팅(SGR), bracketed paste, 창 제목(OSC 0/2)
- 한글: 두 칸 폭, 조합(NFD 자모) 처리, 소프트 키보드에서 한글 입력, 서버 문자셋이 EUC-KR 이어도 변환
- 스크롤백 기본 5,000줄(설정에서 100 ~ 100,000). 손가락으로 끌거나 마우스 휠, `Shift+PgUp/PgDn`
- 색 구성: DeskTerm 다크, PuTTY 클래식, Solarized 다크/라이트, One 다크
- **여러 세션을 탭으로** 열고(`Ctrl+Shift+T`, `Ctrl+Tab`), 덱스에서는 **새 창**으로 띄워 나란히 놓을 수 있습니다. 탭을 길게 누르거나 오른쪽 클릭하면 메뉴(다시 연결, 새 창에서 열기, 닫기)가 나오고, 가운데 클릭은 탭을 닫습니다.
- 앱을 내려도 연결이 끊기지 않도록 포그라운드 서비스로 유지하고, 알림에서 세션 수를 보여 줍니다(알림의 [모두 끊기]).
- 끊기면 ⋮ 메뉴나 탭을 길게 눌러 나오는 메뉴의 [다시 연결] 로 같은 탭에서 다시 접속합니다.

### 특수키 줄 (휴대폰)

휴대폰을 손가락으로 쓸 때만 화면 아래에 나옵니다.

- **덱스(그리고 크롬북 같은 PC 화면)에서는 숨깁니다.** 윈도우 PC 처럼 물리 키보드로 쓰는 환경이라 ESC·Ctrl·방향키·F1~F12 를 키보드로 누르면 됩니다. 접속할 때 화면 키보드도 자동으로 띄우지 않습니다.
- 휴대폰에 블루투스·USB 키보드를 연결해도 숨깁니다. 그 상태에서 화면 키보드를 자판 크기로 띄워 손가락으로 치면 다시 나옵니다.
- 필요하면 ⋮ 메뉴 → **특수키 줄 보이기/숨기기** 로 그 자리에서 바꾸거나, 설정에서 항상 표시/표시 안 함으로 고정할 수 있습니다.

```
ESC  /  -  |  HOME  ↑  END  PGUP  Fn
TAB CTRL ALT ~  ←  ↓  →  PGDN  붙여넣기
```

- `CTRL`, `ALT` 는 한 번 누르면 다음 키 하나에만, 두 번 누르면 고정됩니다. 예: `CTRL` → `c` = Ctrl+C
- `Fn` 을 누르면 `F1`~`F12`, `INS`, `DEL`, `\`, `` ` `` 줄로 바뀝니다.
- 화살표, PGUP/PGDN, DEL 은 누르고 있으면 반복됩니다.

---

## 키보드 단축키 (덱스·블루투스 키보드)

| 단축키 | 동작 |
|---|---|
| `Ctrl+Shift+C` / `Ctrl+Insert` | 복사 |
| `Ctrl+Shift+V` / `Shift+Insert` | 붙여넣기 |
| `Ctrl+Shift+A` | 전체 선택 |
| `Ctrl+Shift+E` | 편집 모드 |
| `Ctrl+Shift+T` | 새 세션 |
| `Ctrl+Shift+W` | 세션 닫기 |
| `Ctrl+Tab` | 다음 탭 |
| `Ctrl+Shift+=` / `Ctrl+Shift+-` / `Ctrl+Shift+0` | 글자 크게 / 작게 / 기본 |
| `Shift+PgUp` / `Shift+PgDn` | 한 화면 위로 / 아래로 스크롤 |
| `Ctrl+마우스 휠` | 글자 크기 |

`Ctrl+C`, `Ctrl+V`, `Ctrl+A` 처럼 Shift 없는 조합은 그대로 서버로 갑니다(셸의 인터럽트, vim, tmux 등이 그대로 동작).
덱스에서 `Meta(⊞)+/` 를 누르면 안드로이드의 단축키 목록에도 위 표가 나옵니다.

## 마우스 · 터치 요약

| 동작 | 마우스 (덱스) | 터치 |
|---|---|---|
| 선택 | 끌기(바로 복사), 두 번/세 번 클릭 | 길게 누른 채 끌기(바로 복사), 길게 누르기/두 번 탭 → 손잡이 |
| 붙여넣기 | 오른쪽 클릭(설정에서 메뉴로 바꿀 수 있음), 가운데 클릭 | 두 손가락으로 톡, 특수키 [붙여넣기], 선택 메뉴, 넓은 화면의 툴바 📋 |
| 스크롤 | 휠 | 끌기, 튕기기 |
| 글자 크기 | `Ctrl+휠` | 두 손가락 핀치, 툴바 A−/A+ |
| 키보드 | — | 화면을 한 번 탭 |

---

## 직접 빌드하기

필요한 것: JDK 17, Android SDK(Platform 37, Build-Tools). Android Studio 가 있으면 SDK 는 이미 있습니다.

```powershell
git clone https://github.com/hulbo/DeskTerm.git
cd DeskTerm
# local.properties 에 SDK 경로 (Android Studio 로 한 번 열면 자동 생성)
#   sdk.dir=C\:\\Android\\Sdk
.\gradlew.bat assembleDebug          # app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat testDebugUnitTest      # 단위 테스트
```

릴리스(서명) 빌드는 서명 키를 `local.properties` 에 적어야 합니다. 이 파일과 키 파일은 git 에 올라가지 않습니다.

```properties
RELEASE_STORE_FILE=signing/dexterm-release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=dexterm
RELEASE_KEY_PASSWORD=...
```

```powershell
.\gradlew.bat assembleRelease        # app\build\outputs\apk\release\app-release.apk (약 4MB, R8 축소)
.\gradlew.bat bundleRelease          # app\build\outputs\bundle\release\app-release.aab (Google Play 용)
```

값이 없으면 release 빌드는 서명 없는 APK 로 나옵니다(설치는 debug APK 를 쓰세요). 같은 키로 서명해야 업데이트 설치가 되므로 **키 파일과 비밀번호는 따로 백업해 두세요.**

### 개발용 SSH 서버로 시험하기

서버가 없어도 PC 에서 테스트용 SSH 서버를 띄워 에뮬레이터로 시험할 수 있습니다.

```powershell
$env:DESKTERM_DEV_SERVER="600"   # 켜 둘 시간(초)
.\gradlew.bat :app:testDebugUnitTest --tests "*DevSshServer*"
```

에뮬레이터 앱에서 `dev@10.0.2.2:2222`, 비밀번호 `dev` 로 접속합니다. `127.0.0.1` 에만 열리므로 밖에서는 접속할 수 없습니다.
(PTY 없이 Git Bash 를 띄우는 간이 서버라 프롬프트와 입력 echo 는 나오지 않습니다. 명령 실행과 출력 확인용입니다.)

## 프로젝트 구조

```
app/src/main/java/kr/hulbo/deskterm/
├── MainActivity.kt          호스트 목록·설정·키 화면 (Jetpack Compose)
├── TerminalActivity.kt      터미널 창: 탭, 툴바, 특수키 줄, 편집 모드, 메뉴
├── ssh/                     JSch 연결, 세션 관리, 포그라운드 서비스, PTY 모드, 문자셋 변환
├── terminal/                xterm 에뮬레이터(파서, 화면 버퍼, 스크롤백, 글자 폭, 키 인코딩)
├── view/                    터미널 그리기·선택·입력(TerminalView), 편집 모드, 특수키 줄
├── data/                    호스트·키·설정 저장, known_hosts, 키스토어 암호화, 빠른 접속 주소 해석
└── ui/                      Compose 화면(호스트, 호스트 편집, SSH 키, 설정, 오픈소스 라이선스)
app/src/main/assets/licenses/ 앱에 싣는 오픈소스 라이선스 원문
app/src/test/                단위 테스트(에뮬레이터, 주소 해석, 키, 실제 SSH 서버와의 통합 테스트)
docs/store/                  스토어용 아이콘(Play 정사각형 · 갤럭시 스쿼클, 512×512)·그래픽 이미지(1024×500)
```

## 사용한 오픈소스

| 라이브러리 | 용도 | 라이선스 |
|---|---|---|
| [JSch (mwiede fork)](https://github.com/mwiede/jsch) | SSH 프로토콜 (JZlib · jBCrypt 포함) | BSD (jBCrypt 는 ISC) |
| [Bouncy Castle](https://www.bouncycastle.org/) | Ed25519 등 암호 알고리즘 | MIT |
| [AndroidX, Jetpack Compose, Material 3](https://developer.android.com/jetpack) | UI | Apache 2.0 |
| [Kotlin, kotlinx.coroutines](https://kotlinlang.org/) | 언어 · 비동기 | Apache 2.0 |
| [Apache MINA SSHD](https://mina.apache.org/sshd-project/) | 테스트용 SSH 서버(앱에는 포함되지 않음) | Apache 2.0 |

앱의 ⚙ 설정 → 정보 → **오픈소스 라이선스** 에서 각 라이선스 원문을 볼 수 있습니다.

## 라이선스

[MIT](LICENSE). 자유롭게 쓰고 고치고 배포할 수 있습니다. 저작권 표시와 라이선스 문구만 남겨 주세요.

DeskTerm 은 개인 프로젝트로 삼성전자, PuTTY 와 관련이 없습니다. Samsung DeX 는 삼성전자의 상표입니다.
