package gov.anzong.androidnga.db.cache

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * 「我的缓存」的帖子索引，字段对应界面缓存列表里展示的那一条 [com.client.androidnga.core.data.model.ThreadPageInfo]。
 * 只保存描述信息（标题、作者、回复数等），正文在 [CachePostEntity] 里。
 *
 * 主键变成 uid + tid：同一个帖子在不同账号下各自有「是否缓存」和阅读进度，
 * 账号之间互不影响。
 */
@Entity(tableName = "cache_topic", primaryKeys = ["uid", "tid"])
data class CacheTopicEntity(
    /** 数据归属账号，读写时必须和当前活动账号一致 */
    val uid: String,
    val tid: Int,
    val subject: String?,
    val author: String?,
    val authorId: Int,
    val fid: Int,
    val replies: Int,
    val lastPoster: String?,
    val postDate: Int,
    val board: String?,
    val titleFont: String?,
    val type: Int,
    val topicMisc: String?,
    val position: Int,
    /** 已缓存的页数，避免进详情前再扫一遍 */
    val pageCount: Int,
    /** 最近一次缓存时间，缓存列表按它倒序 */
    val updatedAt: Long,
    /**
     * 历史兼容列：当前浏览与主动缓存均按 true 入库，列表不再按此列分组，全仓已无读取逻辑；
     * 为避免重建表保留该列。
     */
    @ColumnInfo(defaultValue = "0")
    val isCached: Boolean = false,
    /** 上次停留的页码，1 起；0 表示还没有阅读进度 */
    @ColumnInfo(defaultValue = "0")
    val readPage: Int = 0,
    /** 页内第一个可见条目的位置 */
    @ColumnInfo(defaultValue = "0")
    val readIndex: Int = 0,
    /** 最后读到的楼层号，主楼为 0 */
    @ColumnInfo(defaultValue = "0")
    val readFloor: Int = 0,
    /** 上次阅读时帖子的总楼数（含主楼），只增不减，用来算未读回复 */
    @ColumnInfo(defaultValue = "0")
    val readRows: Int = 0,
    /** 阅读进度更新时间 */
    @ColumnInfo(defaultValue = "0")
    val readAt: Long = 0,
    /**
     * 服务端楼层位置总数（__ROWS，最大 lou + 1）。
     *
     * 本地写入不做取大值保护（仅 0 不覆盖旧值）；服务端删楼是否会减小 `__ROWS` 待抓包实证。
     * 「我的缓存」里点开帖子时拿它和远端比，比本地大就说明有新楼层。
     */
    @ColumnInfo(defaultValue = "0")
    val remoteRows: Int = 0,
    /** 帖子最后修改时间（__T.lastmodify，Unix 秒），用来判断整帖有没有被改过 */
    @ColumnInfo(defaultValue = "0")
    val remoteLastModify: Int = 0,
    /** 帖子最后回复时间（__T.lastpost，Unix 秒），用来判断有没有新回复 */
    @ColumnInfo(defaultValue = "0")
    val remoteLastPost: Int = 0,
    /** 服务端每页容量（__R__ROWS_PAGE），判断本页应有几条 lou 时用，不再硬编码 20 */
    @ColumnInfo(defaultValue = "0")
    val pageCapacity: Int = 0,
    /** 最近一次联网核对的时间，用来做同帖 N 分钟内不重复检查的节流 */
    @ColumnInfo(defaultValue = "0")
    val lastCheckedAt: Long = 0
)
