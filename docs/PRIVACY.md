# DeskTerm 개인정보처리방침

시행일: 2026년 12월 8일

DeskTerm(이전 이름 DeXTerm, 패키지 `kr.hulbo.deskterm`)은 안드로이드 휴대폰과 삼성 덱스에서 쓰는 무료 SSH 터미널 앱입니다.
**DeskTerm 은 개인정보를 수집하지 않으며, 개발자에게 어떤 정보도 보내지 않습니다.**

## 1. 수집하는 정보

없습니다. DeskTerm 에는 개발자가 운영하는 서버가 없고, 광고·통계(애널리틱스)·오류 보고·추적 도구도 들어 있지 않습니다.

## 2. 기기 안에만 저장하는 정보

앱을 쓰려고 사용자가 직접 입력한 내용은 **그 기기 안에만** 저장합니다.

| 정보 | 저장 방식 |
|---|---|
| 저장한 호스트(이름, 주소, 포트, 사용자명, 접속 옵션) | 앱 전용 저장소 |
| 저장을 선택한 비밀번호, SSH 개인키, 키 암호 | 안드로이드 키스토어의 AES-GCM 키로 암호화 |
| 승인한 서버 호스트 키(known hosts), 앱 설정, 불러온 글꼴 | 앱 전용 저장소 |

- 이 정보는 다른 앱이 읽을 수 없고, 구글 백업에도 포함되지 않습니다(앱 백업을 꺼 두었습니다).
- 앱에서 호스트·키를 지우거나 앱을 삭제하면 모두 지워집니다.

## 3. 네트워크 사용

DeskTerm 은 **사용자가 입력한 SSH 서버에만** 접속합니다. 그 서버와 주고받는 내용(로그인 정보, 입력한 명령, 화면 출력)은 SSH 로 암호화되어 사용자와 서버 사이에서만 오갑니다.
접속한 서버가 정보를 어떻게 다루는지는 그 서버를 운영하는 사람이나 조직의 정책을 따릅니다.

## 4. 클립보드

- 사용자가 글자를 골라 복사할 때만 클립보드에 씁니다.
- 사용자가 붙여넣기를 할 때만 클립보드를 읽어 서버로 보냅니다.
- 서버 프로그램(vim, tmux 등)이 OSC 52 로 클립보드에 쓰는 것은 설정에서 끌 수 있습니다. 서버가 클립보드 내용을 읽어 가는 요청에는 응답하지 않습니다.

## 5. 권한

| 권한 | 쓰는 곳 |
|---|---|
| 인터넷, 네트워크 상태 확인 | SSH 서버 접속 |
| 포그라운드 서비스, 알림 | 다른 앱을 쓰는 동안에도 SSH 연결을 유지하고, 알림에 연결 상태를 표시 |
| 진동 | 터미널 벨(BEL) 알림 |

## 6. 제3자 제공

없습니다. 개인정보를 판매하거나 다른 회사에 제공하지 않습니다.

## 7. 아동

DeskTerm 은 서버 관리용 도구이며 아동을 대상으로 하지 않습니다.

## 8. 변경

이 방침이 바뀌면 이 페이지에 새 내용과 시행일을 올립니다.

## 9. 문의

[GitHub Issues](https://github.com/hulbo/DeskTerm/issues) 로 알려 주세요.

---

# DeskTerm Privacy Policy (English)

Effective: December 8, 2026

DeskTerm (formerly DeXTerm, package `kr.hulbo.deskterm`) is a free SSH terminal for Android phones and Samsung DeX.
**DeskTerm does not collect personal data and sends nothing to the developer.**

- **No collection.** The developer runs no servers for the app. There are no ads, analytics, crash reporting or tracking SDKs.
- **Stored only on your device.** Saved hosts (name, address, port, user name, options), known host keys, settings and imported fonts are kept in the app's private storage. Passwords you choose to save, SSH private keys and key passphrases are encrypted with an AES-GCM key held in the Android Keystore. App backup is disabled, so this data is not included in cloud backups. Deleting hosts or keys in the app, or uninstalling it, removes them.
- **Network.** The app connects only to the SSH servers you enter. Everything exchanged with them is encrypted by SSH. How a server handles your data is up to its operator.
- **Clipboard.** The app writes to the clipboard only when you copy, and reads it only when you paste. Remote programs may write to the clipboard via OSC 52 (can be turned off in settings); requests to read the clipboard are ignored.
- **Permissions.** Internet and network state (SSH connections); foreground service and notifications (keep sessions alive in the background and show their status); vibration (terminal bell).
- **Sharing.** None. Data is never sold or shared.
- **Children.** The app is a server administration tool and is not directed at children.
- **Changes** are posted on this page with a new effective date.
- **Contact:** [GitHub Issues](https://github.com/hulbo/DeskTerm/issues).
