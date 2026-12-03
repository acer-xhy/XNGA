package sp.phone.param;

/**
 * 深链 / 外部 Intent 入参的边界校验。
 *
 * <p>这两个列表页在 Manifest 里是 {@code exported="true"} 且带 BROWSABLE，浏览器和 NFC
 * 都能直接拉起，等于任何应用都能构造 extras / data URI。它们本身没有越权能力，
 * 但外部可以把 {@code page} 设成很大的值、把 {@code key}/{@code author} 塞到很长、
 * 或者往 {@code fidGroup} 里塞 {@code &} 之类字符去改变请求参数结构。这里统一收口。</p>
 *
 * <p>只做「范围与长度」约束，不改变合法值的语义：正常从应用内跳转过来的参数原样通过。</p>
 */
public final class ParamGuard {

    /** 帖子页上限。NGA 单帖远达不到这个量级，超过基本可以判定是外部构造。 */
    public static final int MAX_PAGE = 10000;

    /** 搜索关键字 / 作者名的最大长度；超出直接截断，不阻断页面。 */
    public static final int MAX_TEXT_LENGTH = 64;

    /**
     * fid / stid 的绝对值上限。NGA 的版块 id 有负数（网事杂谈 {@code -7}、二次元国家地理
     * {@code -44738} 之类），所以这里按「有符号 id」校验，不能套 {@link #nonNegative(int)}。
     */
    public static final int MAX_ABS_ID = 10_000_000;

    private ParamGuard() {
    }

    /** 页码至少为 1，最多 {@link #MAX_PAGE}。 */
    public static int page(int value) {
        if (value < 1) {
            return 1;
        }
        return Math.min(value, MAX_PAGE);
    }

    /** id 类参数不允许负数（parseInt 失败时是 0，保持原样）。 */
    public static int nonNegative(int value) {
        return Math.max(value, 0);
    }

    /**
     * 有符号 id：保留正负号，只把超出 ±{@link #MAX_ABS_ID} 的值夹回边界。
     *
     * <p>{@code fid} 必须用它而不是 {@link #nonNegative(int)}：网事杂谈等版块的 fid 本身
     * 就是负数，钳成 0 会让请求丢掉 {@code fid} 参数，列表直接空掉。</p>
     */
    public static int signedId(int value) {
        if (value > MAX_ABS_ID) {
            return MAX_ABS_ID;
        }
        if (value < -MAX_ABS_ID) {
            return -MAX_ABS_ID;
        }
        return value;
    }

    /** 文本参数去空白、限长；空串归一成 null，避免拼出 {@code key=&}。 */
    public static String limited(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= MAX_TEXT_LENGTH
                ? trimmed
                : trimmed.substring(0, MAX_TEXT_LENGTH);
    }

    /**
     * fidgroup 只接受字母、数字、下划线（现有取值只有 {@code user}）。
     * 它在 TopicListModel 里是唯一没有 URLEncoder 的字符串参数，必须挡住分隔符。
     */
    public static String fidGroup(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.matches("[A-Za-z0-9_]{1,16}") ? trimmed : null;
    }
}
