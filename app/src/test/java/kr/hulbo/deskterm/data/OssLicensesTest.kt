package kr.hulbo.deskterm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OssLicensesTest {

    private val dir = File("src/main/assets/${OssLicenses.DIR}")

    @Test fun everyComponentHasItsLicenseFile() {
        for (c in OssLicenses.ALL) {
            val f = File(dir, c.file)
            assertTrue("${c.name}: ${f.path} 가 없습니다", f.isFile && f.length() > 100)
        }
    }

    @Test fun noUnusedLicenseFiles() {
        val used = OssLicenses.ALL.map { it.file }.toSet()
        val present = dir.listFiles().orEmpty().map { it.name }.toSet()
        assertEquals(used, present)
    }

    @Test fun licenseTextsKeepTheirCopyrightNotices() {
        assertTrue(File(dir, "jsch.txt").readText().contains("Atsuhiko Yamanaka, JCraft"))
        assertTrue(File(dir, "jzlib.txt").readText().contains("JCraft"))
        assertTrue(File(dir, "jbcrypt.txt").readText().contains("Damien Miller"))
        assertTrue(File(dir, "bouncycastle.txt").readText().contains("Legion of the Bouncy Castle"))
        assertTrue(File(dir, "apache-2.0.txt").readText().contains("Apache License"))
    }

    @Test fun namesAreUnique() {
        assertEquals(OssLicenses.ALL.size, OssLicenses.ALL.map { it.name }.toSet().size)
    }
}
