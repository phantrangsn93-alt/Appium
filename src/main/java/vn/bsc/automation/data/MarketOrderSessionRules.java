package vn.bsc.automation.data;

import vn.bsc.automation.core.market.TradingSession.Phase;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Session rules of the market order types (account owner / BA, 29/11/2026). Pure logic - MarketOrderSessionRulesTest.
 * <ul>
 *   <li>ATO: accepted in the ATO session ("Đã gửi") and before it ("Chờ gửi"); any other session: "Phiên không hợp lệ".</li>
 *   <li>MTL / MOK / MAK: accepted only in the continuous (LO) session ("Đã gửi"); other sessions: invalid session.</li>
 *   <li>ATC: accepted in every session ("Chờ gửi"), in the ATC session itself "Đã gửi".</li>
 *   <li>PLO: accepted only after the ATC session (PLO session, "Đã gửi"); other sessions: invalid session.</li>
 * </ul>
 * After the close (evening): orders are accepted only once the end-of-day batch is done and the system has reopened
 * (BA 29/11/2026) - before that the app refuses with its batch message. ATO / ATC placed then: "Chờ gửi" if the
 * system is open, otherwise the batch refusal ({@link Expected#QUEUED_IF_SYSTEM_OPEN}).
 */
public final class MarketOrderSessionRules {

    /** Expected answer of the app to a market order placed in a given phase. */
    public enum Expected { SENT, QUEUED, QUEUED_IF_SYSTEM_OPEN, INVALID_SESSION }

    /** Message of the invalid-session refusal ("Phiên không hợp lệ", "... không hợp lệ trong phiên ..."). */
    public static final Pattern INVALID_SESSION_MESSAGE = Pattern.compile("(?i)phiên[^\\n]*không hợp lệ|không hợp lệ[^\\n]*phiên");

    /** End-of-day batch refusal ("Hệ thống đã chuyển trạng thái ngừng giao dịch để xử lý các công việc cuối ngày!"). */
    public static final Pattern BATCH_MESSAGE = Pattern.compile("(?i)ngừng giao dịch|cuối ngày|chưa mở cửa");

    /**
     * Outcome text when the app keeps "Xác nhận" LOCKED on the confirmation sheet (no message). BA 12/12/2026: for
     * MTL / MOK / MAK outside the continuous session this IS the expected refusal (PASS).
     */
    public static final String CONFIRM_LOCKED = "Hệ thống không cho xác nhận lệnh (nút Xác nhận bị khoá)";

    private MarketOrderSessionRules() {
    }

    /** Expected answer, or empty when the order type is not ruled here (LO, odd lot, conditional ...). */
    public static Optional<Expected> expected(String orderType, Phase phase) {
        String type = orderType == null ? "" : orderType.toUpperCase(Locale.ROOT);
        return Optional.ofNullable(switch (type) {
            case "ATO" -> phase == Phase.ATO ? Expected.SENT
                    : phase == Phase.PRE_OPEN ? Expected.QUEUED
                    : phase == Phase.CLOSED ? Expected.QUEUED_IF_SYSTEM_OPEN : Expected.INVALID_SESSION;
            case "MTL", "MOK", "MAK" -> phase == Phase.CONTINUOUS ? Expected.SENT : Expected.INVALID_SESSION;
            case "ATC" -> phase == Phase.ATC ? Expected.SENT
                    : phase == Phase.CLOSED ? Expected.QUEUED_IF_SYSTEM_OPEN : Expected.QUEUED;
            case "PLO" -> phase == Phase.PLO ? Expected.SENT : Expected.INVALID_SESSION;
            default -> null;
        });
    }

    public static boolean isBatchMessage(String message) {
        return message != null && BATCH_MESSAGE.matcher(message).find();
    }

    public static boolean isInvalidSessionMessage(String message) {
        return message != null && INVALID_SESSION_MESSAGE.matcher(message).find();
    }

    /** Refusal of an order type outside its session: "Phiên không hợp lệ" message or a locked "Xác nhận". */
    public static boolean isSessionRefusal(String message) {
        return isInvalidSessionMessage(message) || CONFIRM_LOCKED.equals(message);
    }
}
