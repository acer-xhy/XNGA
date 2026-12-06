package gov.anzong.androidnga.base.util;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 本地自然日判定：只问「两个毫秒时间戳是不是同一天」，不关心相隔多久。
 *
 * <p>放在 base 层是为了能被 JVM 单测直接覆盖——调用方（如检查更新）本身依赖
 * Android 的 Handler / Looper，进不了纯 JVM 测试。
 */
public final class LocalDay {

    private LocalDay() {
    }

    /**
     * @param first  毫秒时间戳，&lt;= 0 视为「没有记录」
     * @param second 毫秒时间戳，&lt;= 0 视为「没有记录」
     * @return 两个时间戳是否落在同一个本地自然日；任一无效按「不同天」处理
     */
    public static boolean isSameDay(long first, long second) {
        if (first <= 0L || second <= 0L) {
            return false;
        }
        ZoneId zone = ZoneId.systemDefault();
        return toDate(first, zone).isEqual(toDate(second, zone));
    }

    /** 毫秒时间戳按给定时区落到本地日期 */
    private static LocalDate toDate(long millis, ZoneId zone) {
        return Instant.ofEpochMilli(millis).atZone(zone).toLocalDate();
    }
}
