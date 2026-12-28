package ee.ruslan.collection

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    @Test fun versions() {
        assertTrue(Update.newer("0.6.1", "0.6.0")); assertTrue(Update.newer("0.10.0", "0.9.9")); assertTrue(Update.newer("1.0", "0.9.9"))
        assertFalse(Update.newer("0.6.0", "0.6.0")); assertFalse(Update.newer("0.5.9", "0.6.0")); assertFalse(Update.newer("", "0.6.0"))
    }

    @Test fun news() = assertEquals("•  Новая иконка.\n•  Файл a.apk", Update.news("Скачайте **x.apk**.\n\n- Новая **иконка**.\r\n- Файл `a.apk`\n\nGPL"))

    @Test fun release() {
        val apk = """{"name":"Kinopolka-0.6.1.apk","size":5,"digest":"sha256:ab","browser_download_url":"https://github.com/x/y.apk"}"""
        val v = Update.parse(JSONObject("""{"tag_name":"v0.6.1","body":"- A","assets":[{"name":"n.txt"},$apk]}"""))!!
        assertEquals("0.6.1", v.name); assertEquals("ab", v.sha256); assertEquals(5L, v.size)
        assertNull(Update.parse(JSONObject("""{"tag_name":"v0.6.1","assets":[]}""")))
    }
}
