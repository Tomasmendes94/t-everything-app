package io.github.tomasmendes94.everything.feature.passwords.backup

import io.github.tomasmendes94.everything.core.vault.Login
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ReadCsvTest {

    private fun read(text: String) = ReadCsv.read(text.byteInputStream())

    @Test
    fun chromeAndGoogle() {
        val content = read(
            "\uFEFFname,url,username,password,note\r\n" +
                "Example,https://example.com/login,user@example.com,\"  p\"\"a,ss  \",\"two\r\nlines\"\r\n" +
                "app,android://aGFzaA==@com.example.app/,me,x,\r\n",
        )
        val (web, app) = content.logins
        assertEquals(
            Login("Example", "user@example.com", "  p\"a,ss  ", listOf("https://example.com/login"), note = "two\r\nlines"),
            web,
        )
        assertEquals(emptyList<String>(), app.sites)
        assertEquals(emptyList<Any>(), app.apps)
        assertEquals(mapOf("AndroidApp" to "com.example.app", "Android certificate SHA-512" to "aGFzaA=="), app.extra)
        assertEquals(emptyList<Int>(), content.unreadableLines)
    }

    @Test
    fun eachAppKeepsTheNumberOfItsCertificate() {
        val login = read(
            "name,login_uri,login_username,login_password\n" +
                "Ex,\"androidapp://com.example.a,android://aGFzaA==@com.example.b/\",me,pw\n",
        ).logins.single()
        assertEquals(mapOf("AndroidApp" to "com.example.a", "AndroidApp_1" to "com.example.b", "Android certificate SHA-512_1" to "aGFzaA=="), login.extra)
    }

    @Test
    fun firefox() {
        val login = read(
            "\"url\",\"username\",\"password\",\"httpRealm\",\"formActionOrigin\",\"guid\",\"timeCreated\",\"timeLastUsed\",\"timePasswordChanged\"\r\n" +
                "\"https://example.com\",\"me\",\"pw\",\"realm\",\"https://example.com\",\"{1}\",\"1\",\"2\",\"1700000000000\"",
        ).logins.single()
        assertEquals(1_700_000_000_000, login.passwordAt)
        assertEquals(mapOf("httpRealm" to "realm"), login.extra)
        assertEquals(listOf("https://example.com"), login.sites)
    }

    @Test
    fun bitwarden() {
        val (login, note) = read(
            "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp,archivedDate\n" +
                "Work,1,login,Ex,n,\"PIN: 1\",0,\"https://a.example.com/?x=1,2,https://b.example.com,androidapp://com.example\",me,pw,JBSWY3DP,\n" +
                ",,note,Secret,text,,0,,,,,\n",
        ).logins
        assertEquals(listOf("https://a.example.com/?x=1,2", "https://b.example.com"), login.sites)
        assertEquals(
            mapOf("AndroidApp" to "com.example", "Group" to "Work", "favorite" to "1", "fields" to "PIN: 1", "login_totp" to "JBSWY3DP"),
            login.extra,
        )
        assertEquals(Login(title = "Secret", note = "text", extra = mapOf("type" to "note")), note)
    }

    @Test
    fun onePassword() {
        val login = read(
            "Title,Url,Username,Password,OTPAuth,Favorite,Archived,Tags,Notes\n" +
                "Ex,https://example.com,me,pw,otpauth://totp/x?secret=A,false,false,\"a,b\",n\n",
        ).logins.single()
        assertEquals("Ex", login.title)
        assertEquals("n", login.note)
        assertEquals(mapOf("otp" to "otpauth://totp/x?secret=A", "Tags" to "a,b"), login.extra)
    }

    @Test
    fun lastPass() {
        val (login, note) = read(
            "url,username,password,totp,extra,name,grouping,fav\n" +
                "https://example.com,me,pw,,a note,Ex,Home,0\n" +
                "http://sn,,,,the secret,Note,,0\n",
        ).logins
        assertEquals(Login("Ex", "me", "pw", listOf("https://example.com"), note = "a note", extra = mapOf("Group" to "Home")), login)
        assertEquals(Login("Note", note = "the secret"), note)
    }

    @Test
    fun rowsThatCannotBeReadAreGivenByLine() {
        val content = read(
            "name,url,username,password,note\n" +
                "a,,u,p,\"one\ntwo\"\n" +
                "too,few,values\n" +
                "b,,u,p,n,too many\n" +
                "c,,u,\"p\"x,n\n" +
                "\n" +
                "d,,u,p\"q,n\n" +
                "e,,u,\"never closed,n\nf,,u,p,n\n",
        )
        assertEquals(listOf("a", "d"), content.logins.map { it.title })
        assertEquals("p\"q", content.logins[1].password)
        assertEquals(listOf(4, 5, 6, 9), content.unreadableLines)
    }

    @Test
    fun unknownColumnsAreKept() {
        val login = read("Password,Colour,Colour,\npw,red,blue,x\n").logins.single()
        assertEquals(mapOf("Colour" to "red", "Colour_1" to "blue", "Column 4" to "x"), login.extra)
    }

    @Test
    fun otherFilesAreRefused() {
        assertThrows(NotAPasswordCsvException::class.java) { read("") }
        assertThrows(NotAPasswordCsvException::class.java) { read("date,amount\n1,2\n") }
        assertThrows(NotAPasswordCsvException::class.java) {
            ReadCsv.read("password\n".toByteArray().plus(0xE9.toByte()).inputStream())
        }
    }
}
