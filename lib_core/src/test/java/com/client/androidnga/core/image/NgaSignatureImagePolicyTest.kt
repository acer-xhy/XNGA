package com.client.androidnga.core.image

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [NgaSignatureImagePolicy] 签名档外链图片白名单单元测试。
 */
class NgaSignatureImagePolicyTest {

    @Test
    fun relativeAttachmentPathsAreAllowed() {
        assertTrue(NgaSignatureImagePolicy.isAllowed("./mon_202105/10/-klbw3Q8haa-9rz7ZeT3cSsg-jv.jpeg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("/attachments/mon_202105/10/test.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("file:///android_asset/a2/a2_02.png"))
    }

    @Test
    fun ngaOfficialImageHostsAreAllowed() {
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://img.nga.cn/attachments/mon_202105/10/a.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("http://img7.nga.cn/attachments/mon_202105/10/a.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://img.ngabbs.com/attachments/mon_202105/10/a.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://img.nga.178.com/attachments/mon_202105/10/a.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://user-file.nga.cn/mon_202105/10/a.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://user-file.nga.178.com/mon_202105/10/a.jpg"))
    }

    @Test
    fun whitelistedThirdPartyImageHostsAreAllowed() {
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://i0.hdslb.com/bfs/face/test.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://wx3.sinaimg.cn/mw690/abc.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://pic1.zhimg.com/v2-abc.jpg"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://upload-bbs.miyoushe.com/upload/2024/01/01/a.png"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://card.exophase.com/psn/user.png"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://steamsignature.com/card/0/76561198000000000.png"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://clan.akamai.steamstatic.com/images/12345/a.png"))
    }

    @Test
    fun pathRestrictedHostsRejectWrongPaths() {
        assertFalse(NgaSignatureImagePolicy.isAllowed("https://steamsignature.com/other/a.png"))
        assertFalse(NgaSignatureImagePolicy.isAllowed("https://clan.akamai.steamstatic.com/avatars/a.png"))
        assertFalse(NgaSignatureImagePolicy.isAllowed("https://ossweb-img.qq.com/other/a.png"))
        assertTrue(NgaSignatureImagePolicy.isAllowed("https://ossweb-img.qq.com/upload/webplat/info/lol/a.png"))
    }

    @Test
    fun deadSigDomainAndUnknownExternalDomainsAreBlocked() {
        // 真实样本：tid=23437206 第 60 楼已退役的 sig.ngacn.cc
        assertFalse(NgaSignatureImagePolicy.isAllowed("http://sig.ngacn.cc/OPT/cn-Que-Danas/1295859788.jpg"))
        assertFalse(NgaSignatureImagePolicy.isAllowed("https://sig.nga.cn/OPT/cn-Que-Danas/1295859788.jpg"))
        assertFalse(NgaSignatureImagePolicy.isAllowed("https://example.com/a.jpg"))
        assertFalse(NgaSignatureImagePolicy.isAllowed("javascript:alert(1)"))
        assertFalse(NgaSignatureImagePolicy.isAllowed(""))
        assertFalse(NgaSignatureImagePolicy.isAllowed(null))
    }

    @Test
    fun domainSpoofingAndUserInfoTricksAreBlocked() {
        // 真实样本：tid=23437206 第 64 楼伪装 card.exophase.com 前缀的第三方域名
        assertFalse(
            NgaSignatureImagePolicy.isAllowed(
                "https://card.exophase.com.genshin-card1.getloli.com/detail/rand/230001.png"
            )
        )
        // userinfo 伪造 host
        assertFalse(NgaSignatureImagePolicy.isAllowed("https://img.nga.cn@evil.com/a.jpg"))
        // 后缀拼接伪造
        assertFalse(NgaSignatureImagePolicy.isAllowed("https://img.nga.cn.evil.com/a.jpg"))
    }
}
