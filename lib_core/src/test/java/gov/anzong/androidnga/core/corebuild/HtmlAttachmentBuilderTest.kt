package gov.anzong.androidnga.core.corebuild

import com.client.androidnga.core.data.html.AttachmentData
import com.client.androidnga.core.data.html.HtmlData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlAttachmentBuilderTest {

    private fun htmlData(): HtmlData {
        val data = HtmlData("body")
        val attach = AttachmentData()
        attach.attachmentHost = "img.nga.cn"
        attach.attachUrl = "mon_202612/03/a.png"
        data.attachmentList = mutableListOf(attach)
        return data
    }

    @Test
    fun usesHttpsAndDetailsInsteadOfInlineScript() {
        val out = HtmlAttachmentBuilder().build(htmlData(), ArrayList()).toString()
        assertTrue(out.contains("https://img.nga.cn/attachments/"))
        assertTrue(out.contains("<details>"))
        assertFalse(out.contains("onclick"))
        assertFalse(out.contains("<script"))
    }

    @Test
    fun escapesQuoteInAttachmentUrl() {
        val data = htmlData()
        data.attachmentList!![0]!!.attachUrl = "a' onerror='alert(1)"
        val out = HtmlAttachmentBuilder().build(data, ArrayList()).toString()
        assertFalse(out.contains("onerror='alert(1)"))
    }
}
