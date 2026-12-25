package cn.whalegirl.mobile;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Only event identifiers and bounded numeric measurements cross the storage boundary. */
final class DiagnosticEvents {
    static final int MAX_EVENTS = 100;
    static final long MAX_AGE = 24 * 60 * 60 * 1000L;

    enum Kind {
        CONNECT("鲸鲸无障碍已连接"), DISCONNECT("鲸鲸无障碍断开"),
        BOUND("通知服务已连接"), LOST("通知服务断开"), REBIND("请求重连通知服务"),
        BIND_FAILED("通知重连异常"), TB_ON("TalkBack 开启"), TB_OFF("TalkBack 关闭"),
        START("开始自动回复，已选会话数"), READ("开始只读检查，已选会话数"),
        PORTRAIT("竖屏，宽/高"), LANDSCAPE("横屏或方形窗口，宽/高"),
        STANDBY("在状态页等通知"), ENTER("进入微信"), DIRECT("通知打开聊天"),
        LINK_FAILED("通知入口失效或受系统限制"), BAD_NOTICE("通知解析异常"),
        NOTICE("已接受通知"), HIDDEN("通知缺少可用标题"), UNKNOWN("通知标题未匹配"),
        DUPLICATE("通知匹配多个会话"), CURRENT("已在当前会话"), STALE("过期或重复通知"),
        TYPE("私聊与群类型不符"), FILTER("内容隐藏、非普通文本或隐私过滤"),
        RULE("未命中会话规则"), SELF("跳过近期回显"),
        LIST("等待聊天列表"), NO_TITLE("聊天标题未核实"), NO_EDITOR("未找到唯一输入框"),
        TITLE("标题核对，顶部标签数/标题控件数/可见数/位置有效数/匹配数/冲突"),
        TITLE_REASON("标题控件，隐藏/受保护或其他窗口/类型不符/位置不符/页面标题命中"),
        REFRESH_TITLE("刷新微信控件，系统是否接受"), PAGE_TITLE("已核实页面标题"),
        PARK("列表进入未核实，返回状态页等新通知"), PARK_FAILED("无法自动返回，请点面板"),
        EMPTY("聊天页缺少可用的末条气泡"), READY("聊天已核实"),
        OTHER_WINDOW("微信前台窗口暂不可用，当前窗口不属于微信"),
        FOCUS_LOST("微信前台窗口暂不可用"), FOCUS_BACK("前台窗口恢复，间隔毫秒"),
        UNAVAILABLE("窗口或控件暂不可用"), OPEN("核对目标聊天"), BACK("切换会话"),
        RELOCATE("按已发气泡恢复/仅从下一条开始"),
        NO_ANCHOR("原消息位置丢失"), KEYBOARD("输入框位置变化"), HOLD("等待标题恢复"),
        DRAFT("草稿待检查"), ROLLBACK("尝试清理本轮草稿"), CLEARED("已确认清空本轮草稿"),
        TOO_LONG("来信超过处理上限"), BURST("连发超过处理上限"), THROTTLE("模型请求限频，等待中"),
        INPUT_SKIP("跳过非普通文字或隐私过滤"), MISSED("无法核对通知与实际来信"),
        CONTEXT("本次请求附带的近期问答轮数"),
        BOTTOM_RESULT("滚动复核，原行/现行/相同尾行/条件/第几条/总条数"),
        BOTTOM("输入框遮挡，向最新消息滚动一次，系统是否接受"),
        ROW_CHECK("核对气泡，原行/现行/相同尾行/条件/第几条/总条数"), PAIR("已通过末两条气泡复核"),
        WAIT_ROWS("等待原聊天记录恢复"), UNVERIFIED("会话类型或输入位置未通过核对"),
        REQUEST("请求模型"), ANSWER("获得回复，用时毫秒/长度档"), OBSOLETE("来信变化或任务过期"),
        HTTP("模型 HTTP 状态码"), TIMEOUT("模型请求超时"), NETWORK("模型连接失败"),
        FORMAT("模型响应格式异常"), KEY("模型配置异常"), OUTPUT("模型输出不完整或被过滤"),
        FILL("已填字，长度档"), CHECK("核对完整草稿"), LAYOUT("输入框重新排版"),
        CLIPPED("末条来信被遮挡"), BUTTON("等待发送按钮"), RECOVER("恢复原消息位置"),
        PARTS("长回复分条总数"), PART("分条点击，当前条/总条数"),
        CLICK("已尝试点击发送"), ECHO("微信本机已回显"), UNKNOWN_ECHO("回显未确认"),
        FRAME("列表数/标题数/可辨气泡数/输入框数/输入框高/输入焦点/发送按钮数"),
        POSITION("原气泡行数/当前行数/相同尾行数"),
        TOTAL("通知/命中/请求/生成/填字/点击/回显/模型错误"),
        NAV("切换超时/位置丢失/等待排版/排版恢复/取消草稿/已清理"),
        PAUSE("用户暂停"), READER_STOP("TalkBack 关闭或联动暂停"),
        NO_ACCESS("无障碍断开或通知授权关闭"), LOCK("锁屏或设置变化"),
        QUIET("进入免打扰"), LEFT("离开目标界面"), EXCEPTION("界面异常"),
        STOP_DRAFT("停止，输入框有内容或已变化"), STOP_FILL("停止，填字失败"),
        STOP_CLICK("停止，微信未接受点击"), STOP_TIME("停止，等待超时"),
        STOP_CHAT("停止，聊天身份或窗口变化"), STOP("结束本轮");

        final String title;
        Kind(String title) { this.title = title; }
    }

    private final ArrayDeque<String> rows = new ArrayDeque<>();

    DiagnosticEvents(String encoded, long now) {
        for (String raw : encoded.split("\n")) {
            if (raw.length() > 160) continue;
            String[] fields = raw.split(" ", -1);
            if (fields.length < 2 || fields.length > 10) continue;
            try {
                long at = Long.parseLong(fields[0]);
                if (at < now - MAX_AGE || at > now) continue;
                Kind kind = Kind.valueOf(fields[1]);
                int[] values = new int[fields.length - 2];
                for (int i = 0; i < values.length; i++) values[i] = Integer.parseInt(fields[i + 2]);
                add(at, kind, values);
            } catch (IllegalArgumentException invalid) {
                // Ignore malformed records and unknown codes from other versions.
            }
        }
    }

    void add(long at, Kind kind, int... values) {
        if (values.length > 8) return;
        StringBuilder line = new StringBuilder().append(at).append(' ').append(kind.name());
        for (int value : values) {
            if (value < 0 || value > 999999) return;
            line.append(' ').append(value);
        }
        if(!rows.isEmpty()&&time(rows.peekLast())>at)rows.clear();
        while (!rows.isEmpty() && (rows.size() >= MAX_EVENTS || time(rows.peekFirst()) < at - MAX_AGE))
            rows.removeFirst();
        rows.addLast(line.toString());
    }

    static int lengthBand(int size) {
        return size <= 40 ? 1 : size <= 120 ? 2 : size <= 250 ? 3 : 4;
    }

    private static long time(String row) {
        return Long.parseLong(row.substring(0, row.indexOf(' ')));
    }

    String encode() { return String.join("\n", rows); }

    String display() {
        if (rows.isEmpty()) return "暂无记录，可先检查上方设备和服务状态。\n";
        SimpleDateFormat date = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT);
        StringBuilder out = new StringBuilder();
        for (String row : rows) {
            String[] fields = row.split(" ");
            out.append(date.format(new Date(time(row)))).append("  ")
                    .append(Kind.valueOf(fields[1]).title);
            for (int i = 2; i < fields.length; i++) out.append(i == 2 ? "  " : "/").append(fields[i]);
            out.append('\n');
        }
        return out.toString();
    }
}
