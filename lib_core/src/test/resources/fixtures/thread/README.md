# 帖子三档取数通道的真实报文

同一帖、同一页，三条取数通道各留一份线上抓包，配合 `ThreadChannelFallbackFixtureTest` 做回归。

| 通道 | 地址 / 方式 | 落在这里的文件 |
| --- | --- | --- |
| 1 | `GET read.php?tid=<tid>&page=1&__output=8&noprefix&v2` | `read8.json` |
| 2 | `GET read.php?tid=<tid>&page=1` | `read.html` |
| 3 | `POST app_api.php?__lib=post&__act=list`（表单 `page`、`tid`） | `app_api.json` |

## 用例

| tid | JSON 直出 | 本页楼层 | 说明 |
| --- | --- | --- | --- |
| `48031199` | **截断**（残体停在正文中间） | 17 | 第一档必然失败，用来验证「降级到网页」的起因 |
| `48033369` | 完整 | 19（16 楼被删，两条通道都缺） | 同一帖早前抓到过 11 KB 的残体，是截断间歇性的直接证据 |

两组的网页报文与 app_api 报文，楼号 / pid / 赞数逐楼完全一致（`fallbackChannelsAgreeFloorByFloor` 就是钉这个）。

## 采集方式

线上 `bbs.nga.cn`，带登录 cookie 和 NGA App 的 UA，与客户端实际请求的地址、参数一致：

```bash
CK='ngaPassportUid=...; ngaPassportCid=...'
UA='NGA_skull/7.3.1(iPhone13,2;iOS 16.0)'

curl -s -H "Cookie: $CK" -H "User-Agent: $UA" \
  "https://bbs.nga.cn/read.php?tid=48031199&page=1&__output=8&noprefix&v2" -o read8.json

curl -s -H "Cookie: $CK" -H "User-Agent: $UA" \
  "https://bbs.nga.cn/read.php?tid=48031199&page=1" -o read.html

curl -s -H "Cookie: $CK" -H "User-Agent: $UA" \
  -H 'Content-Type: application/x-www-form-urlencoded' --data 'page=1&tid=48031199' \
  "https://bbs.nga.cn/app_api.php?__lib=post&__act=list" -o app_api.json
```

## 两个坑

- **原始响应是 GB18030**，这里统一转存成 UTF-8，测试直接按 UTF-8 读；不要拿原始字节直接塞进 `readText()`。
- **不能拿 `json.loads` 判断截断**：NGA 的 JSON 本身不合规（`"content":+123`、未转义字符等），客户端是先做几处正则修补再交给 fastjson 的。判断残体只看结尾是否被截在半截（`read8.json` 不以 `}` 结尾）。

`manifest.json` 里有每个文件的字符数、sha256、楼层数、楼号列表和最高赞数，测试全部从它驱动。
