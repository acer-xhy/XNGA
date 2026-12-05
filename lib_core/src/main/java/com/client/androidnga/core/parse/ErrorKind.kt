package com.client.androidnga.core.parse

/**
 * 服务端「明确拒绝」的分类。
 *
 * 只有在响应结构里拿到证据（HTTP 状态码、`__MESSAGE`、无楼层标记的短提示页）时才会产出，
 * 拿不到证据一律返回 null，交给调用方继续换通道取数（截断、空响应、模板变化都属于这一档）。
 */
enum class ErrorKind {
    /** 登录态失效，服务端要求重新登录 */
    NEED_LOGIN,

    /** 没有权限访问该版面 / 该帖 */
    NO_PERMISSION,

    /** 帖子不存在或已被删除 */
    NOT_FOUND,

    /** 页码超出末页 */
    LAST_PAGE,

    /** 请求过于频繁，被限流 */
    RATE_LIMITED,

    /** 服务器暂时不可用 */
    SERVER_BUSY,

    /** `__MESSAGE` 有内容但认不出类别：仍是服务端明确说明，可直接提示原文 */
    SERVER_MESSAGE
}

/**
 * 一次「明确拒绝」的判定结果。
 *
 * @param kind 分类，决定界面上的操作（换账号 / 只提示）
 * @param serverText 服务端给的原文（已清洗 `<br/>` 之类），为空时由调用方按 [kind] 取默认文案
 */
data class Rejection(val kind: ErrorKind, val serverText: String?)
