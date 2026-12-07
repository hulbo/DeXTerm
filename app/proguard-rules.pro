# JSch 는 알고리즘 구현 클래스를 설정 문자열(클래스 이름)로 찾아 리플렉션으로 만든다.
# 이름이 바뀌거나 지워지면 접속 단계에서 "알고리즘 없음"으로 실패하므로 통째로 지킨다.
-keep class com.jcraft.jsch.** { *; }

# JSch 의 Ed25519 / X25519 / ChaCha20 / ML-KEM 구현이 BouncyCastle 경량 API 를 쓴다.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# JSch 가 선택적으로만 참조하는(안드로이드에 없는) 라이브러리들.
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.newsclub.net.unix.**
-dontwarn com.sun.jna.**
-dontwarn javax.naming.**
-dontwarn java.lang.invoke.**
