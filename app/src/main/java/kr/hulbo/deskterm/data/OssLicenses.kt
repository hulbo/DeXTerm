package kr.hulbo.deskterm.data

/** 저장소·문서 주소. 옛 주소(hulbo/DeXTerm)는 GitHub 가 이 주소로 넘겨 준다. */
object AppLinks {
    const val REPO = "https://github.com/hulbo/DeskTerm"
    const val LICENSE = "$REPO/blob/main/LICENSE"
    const val PRIVACY = "$REPO/blob/main/docs/PRIVACY.md"
}

/**
 * 앱에 들어간 오픈소스 구성요소와 라이선스 고지.
 * BSD · MIT · ISC · Apache 2.0 은 배포물에 저작권과 라이선스 문구를 함께 넣어야 하므로,
 * 본문은 `src/main/assets/licenses/` 의 원문 파일을 그대로 보여 준다.
 */
object OssLicenses {
    data class Component(
        val name: String,
        val url: String,
        val license: String,
        /** `assets/licenses/` 아래 파일 이름. */
        val file: String,
    )

    const val DIR = "licenses"

    val ALL = listOf(
        Component("JSch (mwiede fork)", "https://github.com/mwiede/jsch", "BSD", "jsch.txt"),
        Component("JZlib (JSch 에 포함)", "https://github.com/ymnk/jzlib", "BSD", "jzlib.txt"),
        Component("jBCrypt (JSch 에 포함)", "https://www.mindrot.org/projects/jBCrypt/", "ISC", "jbcrypt.txt"),
        Component("Bouncy Castle", "https://www.bouncycastle.org/", "MIT", "bouncycastle.txt"),
        Component("Kotlin 표준 라이브러리 · kotlinx.coroutines", "https://kotlinlang.org/", "Apache 2.0", "apache-2.0.txt"),
        Component("AndroidX Core · Activity · Lifecycle", "https://developer.android.com/jetpack/androidx", "Apache 2.0", "apache-2.0.txt"),
        Component("Jetpack Compose · Material 3 · Material Icons", "https://developer.android.com/develop/ui/compose", "Apache 2.0", "apache-2.0.txt"),
    )
}
