package vn.bsc.automation.unit;

import org.testng.annotations.Test;
import vn.bsc.automation.core.market.TradingSession;
import vn.bsc.automation.core.market.TradingSession.Phase;
import vn.bsc.automation.data.MarketOrderSessionRules;
import vn.bsc.automation.data.MarketOrderSessionRules.Expected;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Trading-day phases (sessions.properties) and the market order session rules (BA 29/11/2026). No device. */
public class MarketOrderSessionRulesTest {

    /** A normal trading day (Monday 30/11/2026). */
    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(LocalDate.of(2026, 11, 30), LocalTime.of(h, m), TradingSession.VN);
    }

    @Test(groups = "unit")
    public void hosePhasesFollowTheSessionTable() {
        assertThat(TradingSession.phase("HOSE", at(8, 30))).isEqualTo(Phase.PRE_OPEN);
        assertThat(TradingSession.phase("HOSE", at(9, 5))).isEqualTo(Phase.ATO);
        assertThat(TradingSession.phase("HOSE", at(10, 0))).isEqualTo(Phase.CONTINUOUS);
        assertThat(TradingSession.phase("HOSE", at(12, 0))).isEqualTo(Phase.BREAK);
        assertThat(TradingSession.phase("HOSE", at(14, 35))).isEqualTo(Phase.ATC);
        assertThat(TradingSession.phase("HOSE", at(20, 0))).isEqualTo(Phase.CLOSED);
        assertThat(TradingSession.phase("HNX", at(14, 50))).isEqualTo(Phase.PLO);
        // Sunday: closed all day
        assertThat(TradingSession.phase("HOSE", ZonedDateTime.of(LocalDate.of(2026, 11, 29), LocalTime.of(10, 0),
                TradingSession.VN))).isEqualTo(Phase.CLOSED);
    }

    @Test(groups = "unit")
    public void atoIsSentInAtoQueuedBeforeAndRejectedInOtherSessions() {
        assertThat(MarketOrderSessionRules.expected("ATO", Phase.ATO)).contains(Expected.SENT);
        assertThat(MarketOrderSessionRules.expected("ATO", Phase.PRE_OPEN)).contains(Expected.QUEUED);
        // evening: only once the end-of-day batch is done and the system reopened
        assertThat(MarketOrderSessionRules.expected("ATO", Phase.CLOSED)).contains(Expected.QUEUED_IF_SYSTEM_OPEN);
        for (Phase p : new Phase[]{Phase.CONTINUOUS, Phase.BREAK, Phase.ATC, Phase.PLO}) {
            assertThat(MarketOrderSessionRules.expected("ATO", p)).as("ATO trong " + p).contains(Expected.INVALID_SESSION);
        }
    }

    @Test(groups = "unit")
    public void mtlMokMakOnlyInTheContinuousSession() {
        for (String type : new String[]{"MTL", "MOK", "MAK"}) {
            assertThat(MarketOrderSessionRules.expected(type, Phase.CONTINUOUS)).contains(Expected.SENT);
            for (Phase p : new Phase[]{Phase.PRE_OPEN, Phase.ATO, Phase.BREAK, Phase.ATC, Phase.PLO, Phase.CLOSED}) {
                assertThat(MarketOrderSessionRules.expected(type, p)).as(type + " trong " + p).contains(Expected.INVALID_SESSION);
            }
        }
    }

    @Test(groups = "unit")
    public void atcIsAcceptedInEverySessionAndSentInAtc() {
        assertThat(MarketOrderSessionRules.expected("ATC", Phase.ATC)).contains(Expected.SENT);
        assertThat(MarketOrderSessionRules.expected("ATC", Phase.CLOSED)).contains(Expected.QUEUED_IF_SYSTEM_OPEN);
        for (Phase p : new Phase[]{Phase.PRE_OPEN, Phase.ATO, Phase.CONTINUOUS, Phase.BREAK, Phase.PLO}) {
            assertThat(MarketOrderSessionRules.expected("ATC", p)).as("ATC trong " + p).contains(Expected.QUEUED);
        }
    }

    @Test(groups = "unit")
    public void ploOnlyAfterTheAtcSession() {
        assertThat(MarketOrderSessionRules.expected("PLO", Phase.PLO)).contains(Expected.SENT);
        for (Phase p : new Phase[]{Phase.PRE_OPEN, Phase.ATO, Phase.CONTINUOUS, Phase.BREAK, Phase.ATC, Phase.CLOSED}) {
            assertThat(MarketOrderSessionRules.expected("PLO", p)).as("PLO trong " + p).contains(Expected.INVALID_SESSION);
        }
    }

    @Test(groups = "unit")
    public void limitOrdersAreNotRuledHere() {
        assertThat(MarketOrderSessionRules.expected("LO", Phase.CONTINUOUS)).isEmpty();
        assertThat(MarketOrderSessionRules.expected("ODDLOT", Phase.CLOSED)).isEmpty();
    }

    @Test(groups = "unit")
    public void invalidSessionMessageIsRecognised() {
        assertThat(MarketOrderSessionRules.isInvalidSessionMessage("Phiên không hợp lệ")).isTrue();
        assertThat(MarketOrderSessionRules.isInvalidSessionMessage("Loại lệnh không hợp lệ trong phiên hiện tại")).isTrue();
        assertThat(MarketOrderSessionRules.isInvalidSessionMessage("Đặt mua AAA KL 100 thành công")).isFalse();
        assertThat(MarketOrderSessionRules.isInvalidSessionMessage("Số dư không đủ")).isFalse();
        // BA 12/12/2026: a locked "Xác nhận" (no message) is the expected refusal too
        assertThat(MarketOrderSessionRules.isSessionRefusal(MarketOrderSessionRules.CONFIRM_LOCKED)).isTrue();
        assertThat(MarketOrderSessionRules.isSessionRefusal("Phiên không hợp lệ")).isTrue();
        assertThat(MarketOrderSessionRules.isSessionRefusal("Số dư không đủ")).isFalse();
        assertThat(MarketOrderSessionRules.isBatchMessage(
                "Hệ thống đã chuyển trạng thái ngừng giao dịch để xử lý các công việc cuối ngày!")).isTrue();
        assertThat(MarketOrderSessionRules.isBatchMessage("Đặt mua AAA KL 100 thành công")).isFalse();
    }
}
