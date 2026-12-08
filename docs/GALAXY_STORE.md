# 갤럭시 스토어에 올리기

DeskTerm 을 삼성 **갤럭시 스토어**에 무료 앱으로 올리는 순서와, 셀러 포털에 그대로 붙여 넣을 내용입니다.
덱스를 쓰는 사람은 모두 갤럭시 기기를 쓰므로 대상이 딱 맞고, **가입비·연회비가 없으며 Google Play 같은 "테스터 12명 · 14일" 조건도 없습니다.**

셀러 포털의 메뉴 이름과 입력 칸은 바뀔 수 있으니 화면 안내를 우선으로 따르세요. 삼성 문서에 정확한 규격이 없는 항목은 "포털 안내를 따름"이라고 적었습니다.

- [1. 판매자 등록 (처음 한 번)](#1-판매자-등록-처음-한-번)
- [2. 올릴 파일: APK](#2-올릴-파일-apk)
- [3. 앱 등록 탭별 입력 내용](#3-앱-등록-탭별-입력-내용)
- [4. 심사 담당자에게 남길 말과 시연 영상](#4-심사-담당자에게-남길-말과-시연-영상)
- [5. 제출 전 점검표](#5-제출-전-점검표)
- [6. 업데이트할 때](#6-업데이트할-때)

---

## 1. 판매자 등록 (처음 한 번)

1. **삼성 계정**을 만듭니다(갤럭시 폰에 로그인한 계정이면 그대로 써도 됩니다). 계정의 **국가가 셀러 포털 국가로 정해지고, 등록 뒤에는 바꿀 수 없습니다.** 대한민국인지 확인하세요.
2. [셀러 포털](https://seller.samsungapps.com) 에서 **Sign Up Now** 로 가입합니다. 유형은 개인(**Private Seller**)을 고릅니다.
3. **커머셜 셀러(Commercial Seller) 신청**을 합니다. 무료 앱이라도 배포하려면 이 상태가 필요합니다.
   - 이름은 **신분증의 이름과 똑같이**(줄이지 말고) 적습니다. 정산 정보(은행 계좌 또는 PayPal)의 예금주 이름도 같아야 하고, 계좌의 나라는 셀러 포털 국가와 같아야 합니다.
   - 한국 국적이면 서류를 한국어로 내도 됩니다.
   - **Gmail 같은 공용 메일을 쓰면 이유를 적으라고 합니다.** 아래 문장을 쓰면 됩니다.

     ```
     개인 개발자로 별도 도메인이 없어 개인 Gmail 주소를 사용합니다.
     I am an individual developer without my own domain, so I use my personal Gmail address.
     ```
   - 승인까지 며칠(해외 계좌는 최대 영업일 10일) 걸립니다. 반려되면 사유를 확인해 다시 신청하세요.
4. 앱 정보에는 개발자 이름, 연락처, 주소, 지원 이메일을 넣는 칸이 있고 **스토어 화면에 보일 수 있습니다.** 공개돼도 괜찮은 연락처를 쓰세요.

## 2. 올릴 파일: APK

**AAB 가 아니라 APK 를 올리세요.** AAB 를 올리면 갤럭시 스토어가 서명 키를 관리하게 되어, 갤럭시 스토어 버전과 GitHub 릴리스 APK 가 서로 덮어 설치되지 않습니다. APK 를 올리면 GitHub 릴리스와 **같은 파일, 같은 서명**이라 어느 쪽으로 깔았든 업데이트가 이어집니다.

| 항목 | DeskTerm 1.1.0 | 갤럭시 스토어 조건 |
|---|---|---|
| 파일 | `dist\DeskTerm-1.1.0.apk` (= [GitHub 릴리스](https://github.com/hulbo/DeskTerm/releases/latest)의 APK) | APK 또는 AAB |
| 패키지 | `kr.hulbo.deskterm` | 한 번 등록하면 바꿀 수 없음 |
| target API | 36 | 33 이상 |
| 64비트 | 포함(arm64-v8a, x86_64) | 64비트 바이너리 1개 이상 |
| 디버그 | 꺼짐(릴리스 빌드) | `debuggable=false` |

새로 빌드하려면:

```powershell
.\gradlew.bat assembleRelease
```

결과: `app\build\outputs\apk\release\app-release.apk`

## 3. 앱 등록 탭별 입력 내용

셀러 포털에서 새 앱 추가 → 아래 탭을 차례로 채웁니다. **탭마다 [저장]을 눌러야** 다음 탭으로 넘어가도 내용이 남습니다.

### App Information (앱 정보)

**판매 국가**를 한국만 고르면 한국어로만 등록해도 됩니다. **두 나라 이상**에 내려면 기본 언어를 **영어**로 하고 영어 제목·설명이 있어야 합니다(한국어는 추가 언어로 넣기).

| 항목 | 한국어 | English |
|---|---|---|
| 앱 이름 | `DeskTerm - SSH 터미널` | `DeskTerm - SSH Terminal` |
| 카테고리 | 도구(없으면 가장 가까운 일반 카테고리) | Tools |
| 태그 | SSH, 터미널, 리눅스, 서버, 원격 접속 | SSH, terminal, Linux, server, remote |
| 개인정보처리방침 URL | `https://github.com/hulbo/DeskTerm/blob/main/docs/PRIVACY.md` | 같음(영문 포함) |
| 지원 URL | `https://github.com/hulbo/DeskTerm/issues` | 같음 |
| 연령 등급 | 모든 연령 / 가장 낮은 등급 (폭력·선정성·도박·사용자 간 콘텐츠 공유 모두 없음) | |

**설명 (한국어)**

```
DeskTerm 은 휴대폰, 태블릿, 삼성 덱스에서 쓰는 무료 SSH 터미널입니다. 광고가 없고, 개인정보를 모으지 않습니다.

주소 하나 넣고 접속하고, 마우스로 끌면 복사, 오른쪽 클릭이면 붙여넣기. 휴대폰 손가락으로도 복사·붙여넣기가 쉽도록 만들었습니다.

■ 복사 · 붙여넣기
• 마우스: 끌면 바로 복사, 오른쪽 클릭으로 붙여넣기, 두 번 클릭은 단어, 세 번 클릭은 줄
• 손가락: 길게 눌러 진동이 오면 끌어서 여러 줄 선택, 손을 떼면 복사
• 두 손가락으로 가볍게 톡 하면 붙여넣기
• 키보드: Ctrl+Shift+C / Ctrl+Shift+V
• 여러 줄을 붙여넣어도 셸과 vim 이 한 번에 받는 bracketed paste

■ 편집 모드
화면 내용 전체를 일반 텍스트처럼 열어 원하는 만큼 골라 복사하고, 보낼 명령을 고친 다음 터미널로 보냅니다.

■ 삼성 덱스
• 창 크기를 바꾸면 서버의 터미널 크기도 바로 맞춰짐
• 세션을 새 창으로 떼어 나란히 배치
• 덱스와 물리 키보드에서는 화면 아래 특수키 줄을 숨기고 PC 처럼 키보드로 사용

■ 접속
• user@host:port 만 넣고 바로 접속, 사용자명과 비밀번호는 터미널 안에서 입력
• 처음 접속하는 서버의 호스트 키 지문 확인, 키가 바뀌면 경고
• 자주 쓰는 서버 저장, 접속 후 자동 실행 명령, keepalive, 압축, 포트 포워딩
• SSH 키 만들기(Ed25519, RSA, ECDSA)와 가져오기(OpenSSH, PEM, PuTTY .ppk)
• 비밀번호와 개인키는 안드로이드 키스토어로 암호화해 기기 안에만 저장

■ 터미널
• xterm 호환: 256색과 트루컬러, vim · htop · tmux, 마우스 지원
• 한글 두 칸 폭과 한글 입력, EUC-KR / CP949 서버
• 글자 크기: 두 손가락 확대, A−/A+ 버튼, Ctrl+휠
• 여러 세션을 탭으로 열기, 다른 앱을 써도 연결 유지(알림에서 상태 확인과 모두 끊기)
• 휴대폰 터치에서는 ESC, Ctrl, Alt, 방향키, F1~F12 특수키 줄

■ 오픈소스
소스 코드: https://github.com/hulbo/DeskTerm (MIT 라이선스)

DeskTerm 은 개인이 만든 앱으로 삼성전자, PuTTY 와 관련이 없습니다. Samsung DeX 는 삼성전자의 상표입니다.
```

**Description (English)**

```
DeskTerm is a free SSH terminal for phones, tablets and Samsung DeX. No ads, and no personal data collected.

Enter an address and connect. Drag with the mouse to copy, right-click to paste. Copy and paste are just as easy with your fingers on a phone.

■ Copy & paste
• Mouse: drag to copy instantly, right-click to paste, double-click selects a word, triple-click a line
• Touch: long-press until it vibrates, then drag across lines; lift to copy
• Two-finger tap to paste
• Keyboard: Ctrl+Shift+C / Ctrl+Shift+V
• Bracketed paste, so shells and vim receive multi-line pastes in one go

■ Edit mode
Open the whole screen as plain text, select exactly what you need, edit a command and send it to the terminal.

■ Samsung DeX
• Resizing the window resizes the server's terminal immediately
• Detach a session into its own window and place windows side by side
• With DeX or a physical keyboard, the on-screen extra-keys row is hidden so you type like on a PC

■ Connections
• Just enter user@host:port; user name and password are asked inside the terminal
• Host key fingerprint check on first connection, warning if a key changes
• Saved hosts, startup command, keepalive, compression, port forwarding
• Create (Ed25519, RSA, ECDSA) and import (OpenSSH, PEM, PuTTY .ppk) SSH keys
• Passwords and private keys are encrypted with the Android Keystore and never leave the device

■ Terminal
• xterm compatible: 256 colors and true color, vim, htop, tmux, mouse support
• Korean double-width characters and input, EUC-KR / CP949 servers
• Font size: pinch, A−/A+ buttons, Ctrl+wheel
• Multiple sessions in tabs; stays connected while you use other apps (status and "Disconnect all" in the notification)
• On phone touch screens: an extra-keys row with ESC, Ctrl, Alt, arrows and F1–F12

■ Open source
Source code: https://github.com/hulbo/DeskTerm (MIT License)

DeskTerm is an independent app and is not affiliated with Samsung Electronics or PuTTY. Samsung DeX is a trademark of Samsung Electronics.
```

**그래픽**

| 항목 | 파일 |
|---|---|
| 앱 아이콘 512×512 PNG | [`docs/store/galaxy-icon-512.png`](store/galaxy-icon-512.png) — 갤럭시 폰에 보이는 아이콘(스쿼클 모양)과 같게, 바깥은 투명 |
| 스크린샷 | **4장 이상**(최대 8장 정도). 크기·비율은 포털 안내를 따름. 아래 구성 참고 |
| 그 밖의 홍보 이미지 | 포털이 요구하면 [`docs/store/feature-graphic.png`](store/feature-graphic.png)(1024×500)를 맞춰 쓰세요 |

스크린샷은 **실제 기기에서, 실제 서버에 접속한 화면**으로 찍어야 합니다(삼성 심사는 스크린샷과 설명이 실제 앱과 다르면 반려합니다).

1. 휴대폰: 색이 있는 `ls` 와 프롬프트가 보이는 터미널
2. 휴대폰: 손가락으로 여러 줄을 끌어 고른 화면(복사 메뉴가 보이게)
3. 휴대폰: 편집 모드
4. 휴대폰: 저장한 호스트 목록
5. 덱스: 창 두 개를 나란히 띄운 화면(덱스 지원이 한눈에 보임)
6. 덱스: 마우스로 끌어 선택한 화면

**서버 주소, 사용자명, 회사 정보가 보이면 가리거나** 시험용 서버([테스트 설명서 2번](TESTING.md#2-시험할-ssh-서버-준비)의 Termux 등)로 찍으세요.

### Binary (바이너리)

- [2번](#2-올릴-파일-apk)의 **APK** 를 올립니다.
- 지원 기기는 전체(휴대폰, 태블릿, 폴더블)로 둡니다. 덱스·크롬북처럼 터치스크린이 없는 기기에서도 설치되도록 앱에 설정되어 있습니다.

### Country/Region & Price (국가와 가격)

- 가격: **무료**
- 국가: 처음엔 **대한민국**만 고르면 한국어 설명만으로 끝납니다. 다른 나라를 더하려면 App Information 의 기본 언어를 영어로 바꾸고 영어 설명을 넣으세요.

### Publication (공개)

- 심사를 통과하면 바로 공개하거나 날짜를 정할 수 있습니다. 처음엔 **바로 공개**가 편합니다.

### In App Purchase

- 쓰지 않습니다.

### Data Safety (데이터 보안)

Google Play 와 같습니다.

| 질문 | 답변 |
|---|---|
| 사용자 데이터를 수집하나요? | **아니요** |
| 사용자 데이터를 제3자와 공유하나요? | **아니요** |
| (참고) 이유 | 개발자 서버가 없고 광고·통계 SDK 가 없습니다. 기기에만 저장하는 정보(호스트, 암호화한 비밀번호·키, 설정)는 밖으로 나가지 않고, 사용자가 입력한 SSH 서버와 주고받는 내용은 SSH 로 암호화되어 개발자가 볼 수 없습니다. |

### Review (심사)

[4번](#4-심사-담당자에게-남길-말과-시연-영상)의 글을 심사팀 의견 칸(*Please Enter Comments to The Review Team*)에 넣고 제출합니다.

## 4. 심사 담당자에게 남길 말과 시연 영상

DeskTerm 은 SSH 서버가 있어야 기능을 볼 수 있으므로, 심사 담당자에게 사정을 알리고 **시연 영상**을 붙이는 게 좋습니다. 삼성 점검표도 이 칸에 직접 찍은 시연 영상을 넣을 수 있다고 안내합니다.

```
DeskTerm 은 SSH 터미널 앱입니다. 앱 자체의 회원가입이나 로그인은 없습니다.
기능을 보려면 SSH 서버가 필요합니다. 첫 화면 '빠른 접속'에 user@host(포트가 22 가 아니면 user@host:port)를 넣고 [접속]하면, 서버 키 확인(y) 뒤 터미널 안에서 비밀번호를 묻습니다.
서버 없이도 앱 실행, 호스트 저장, SSH 키 만들기, 설정, 오픈소스 라이선스 화면은 확인할 수 있습니다.
시연 영상: <영상 링크>

DeskTerm is an SSH terminal app. There is no account sign-up or login in the app itself.
An SSH server is needed to see the terminal features. Enter user@host (or user@host:port) in "빠른 접속" (Quick connect) on the first screen and tap [접속] (Connect); after confirming the host key (y), the password is asked inside the terminal.
Without a server you can still check app launch, saving hosts, SSH key generation, settings and the open-source licenses screen.
Demo video: <video link>
```

**시연 영상** (휴대폰 빠른 설정의 화면 녹화로 1~2분, YouTube 일부 공개 링크 등)

1. 앱 실행 → 빠른 접속으로 서버 접속 → `ls` 실행
2. 길게 눌러 끌어서 여러 줄 복사 → 두 손가락 톡으로 붙여넣기
3. ✏️ 편집 모드 열고 닫기
4. 홈으로 나갔다 돌아와도 연결 유지, 알림의 세션 표시
5. (가능하면) 덱스에서 마우스로 끌어 복사, 오른쪽 클릭 붙여넣기

> 심사용 서버 계정을 줄 수 있다면, 심사 동안만 쓰는 **임시 계정**(권한을 최소로)을 만들어 주소와 계정을 적고, 심사가 끝나면 지우세요. 실제로 쓰는 서버의 계정은 적지 마세요.

## 5. 제출 전 점검표

삼성 자체 점검표에서 이 앱에 해당하는 것만 추렸습니다.

- [ ] 셀러 포털에 넣은 **앱 이름·아이콘**이 기기에 보이는 것과 같다(DeskTerm, 남색 모니터 아이콘)
- [ ] **설명과 스크린샷**이 실제 앱과 같다(다른 앱 화면이나 합성 이미지 없음)
- [ ] 실제 갤럭시 기기에서 설치 → 실행 → 접속 → 종료까지 **멈추거나 강제 종료되지 않는다**([테스트 설명서](TESTING.md)로 확인)
- [ ] 릴리스 APK 를 올렸다(디버그 APK 아님)
- [ ] 개인정보처리방침 링크가 열린다
- [ ] 이름과 아이콘에 다른 회사의 상표나 로고가 없다(DeX·Galaxy·PuTTY 는 설명에서 "지원/관련 없음"으로만 언급)

## 6. 업데이트할 때

1. `app/build.gradle.kts` 의 `versionCode` 를 1 올리고 `versionName` 을 바꿉니다.
2. `.\gradlew.bat assembleRelease` 로 APK 를 만들고, **같은 APK** 를 GitHub 릴리스와 갤럭시 스토어(Binary 탭에서 새 버전 등록) 양쪽에 올립니다.
3. 바뀐 점을 적고 다시 심사를 받습니다.
