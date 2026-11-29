package vn.bsc.automation.unit;

import org.testng.annotations.Test;
import vn.bsc.automation.data.MenuTransactionRules;
import vn.bsc.automation.data.MenuTransactionRules.Expected;
import vn.bsc.automation.screens.PriceBoardScreen;
import vn.bsc.automation.screens.TransactionFormScreen;

import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/** Owner rules for menu transactions and the parsers they rely on - no device needed. */
public class MenuTransactionRulesTest {

    private final MenuTransactionRules rules = new MenuTransactionRules(500_000, LocalTime.of(19, 0));
    private static final LocalTime DAY = LocalTime.of(10, 0);

    @Test(groups = "unit")
    public void ccpDepositBelowMinimumMustBeRefusedForTheFee() {
        assertThat(rules.expected("NOP_RUT_TIEN_CCP", "NOP_KY_QUY_CCP", 10_000, 2_000_000, DAY)).isEqualTo(Expected.CCP_BELOW_FEE);
        assertThat(rules.expected("NOP_RUT_TIEN_CCP", "NOP_KY_QUY_CCP", 500_000, 2_000_000, DAY)).isEqualTo(Expected.SUCCESS);
        // withdrawals are not concerned by the fee rule
        assertThat(rules.expected("NOP_RUT_TIEN_CCP", "RUT_KY_QUY_CCP", 10_000, 2_000_000, DAY)).isEqualTo(Expected.SUCCESS);
    }

    @Test(groups = "unit")
    public void moneyTransferFromTheCutoffMustBeRefusedOutOfHours() {
        assertThat(rules.expected("CHUYEN_TIEN", "CHUYEN_TIEN_NOI_BO", 10_000, 1_000_000, LocalTime.of(18, 59)))
                .isEqualTo(Expected.SUCCESS);
        assertThat(rules.expected("CHUYEN_TIEN", "CHUYEN_TIEN_NOI_BO", 10_000, 1_000_000, LocalTime.of(19, 0)))
                .isEqualTo(Expected.OUT_OF_HOURS);
        assertThat(rules.expected("CHUYEN_TIEN", "CHUYEN_TIEN_RA_NGOAI", 10_000, 1_000_000, LocalTime.of(22, 30)))
                .isEqualTo(Expected.OUT_OF_HOURS);
        // the cut-off is a money-transfer rule only
        assertThat(rules.expected("NOP_RUT_TIEN_PHAI_SINH", "NOP_TIEN_PHAI_SINH", 10_000, 1_000_000, LocalTime.of(21, 0)))
                .isEqualTo(Expected.SUCCESS);
    }

    @Test(groups = "unit")
    public void amountAboveTheBalanceMustBeRefused() {
        assertThat(rules.expected("NOP_RUT_TIEN_CCP", "RUT_KY_QUY_CCP", 10_000, 0, DAY)).isEqualTo(Expected.INSUFFICIENT);
        assertThat(rules.expected("PHONG_GIAI_TOA_TIEN_BIDV", "GIAI_TOA_TIEN", 10_000, 9_999, DAY)).isEqualTo(Expected.INSUFFICIENT);
        assertThat(rules.expected("PHONG_GIAI_TOA_TIEN_BIDV", "GIAI_TOA_TIEN", 10_000, 10_000, DAY)).isEqualTo(Expected.SUCCESS);
        assertThat(rules.expected("CHUYEN_CHUNG_KHOAN", "", 2, 1, DAY)).isEqualTo(Expected.INSUFFICIENT);
    }

    @Test(groups = "unit")
    public void rulesApplyInOrderFeeThenHoursThenBalance() {
        // CCP under the minimum with no balance: the fee message comes first (seen on production 25/11/2026)
        assertThat(rules.expected("NOP_RUT_TIEN_CCP", "NOP_KY_QUY_CCP", 10_000, 0, DAY)).isEqualTo(Expected.CCP_BELOW_FEE);
        // transfer after hours with no balance: out of hours first
        assertThat(rules.expected("CHUYEN_TIEN", "CHUYEN_TIEN_NOI_BO", 10_000, 0, LocalTime.of(20, 0))).isEqualTo(Expected.OUT_OF_HOURS);
    }

    @Test(groups = "unit")
    public void refusalMessagesSeenOnProductionAreRecognised() {
        assertThat(Expected.CCP_BELOW_FEE.matches("Số tiền phải lớn hơn số tiền phí và VAT!\n2E9FCC4BBA")).isTrue();
        assertThat(Expected.OUT_OF_HOURS.matches("Ngoài giờ giao dịch\n2E9FCC4BBA")).isTrue();
        assertThat(Expected.INSUFFICIENT.matches("Số tiền chuyển phải nhỏ hơn hoặc bằng số tiền tối đa được chuyển")).isTrue();
        assertThat(Expected.INSUFFICIENT.matches("Số dư không đủ")).isTrue();
        // wrong refusals must not pass as the expected one
        assertThat(Expected.OUT_OF_HOURS.matches("Trạng thái corebank của tiểu khoản không hợp lệ!")).isFalse();
        assertThat(Expected.INSUFFICIENT.matches("Chuyển tiền thành công")).isFalse();
        assertThat(Expected.SUCCESS.matches("Chuyển tiền thành công")).isFalse();
    }

    @Test(groups = "unit")
    public void priceBoardRowsExcludeNewsRows() {
        assertThat(PriceBoardScreen.isStockRow("BSI\n|\nHOSE\nCông ty Cổ phần Chứng khoán BIDV\n27.50\n560,800\n+0.30\n+1.10%")).isTrue();
        assertThat(PriceBoardScreen.isStockRow("TNG\nHNX | 23/11/2026 15:41\nTNG: Báo cáo thay đổi sở hữu")).isFalse();
        assertThat(PriceBoardScreen.isStockRow("Tin tức")).isFalse();
        assertThat(PriceBoardScreen.isStockRow(null)).isFalse();
    }

    @Test(groups = "unit")
    public void releaseFormReadsReleasableAmountBeforeAvailableBalance() {
        // the Giải toả form shows both; the transaction takes from "Số tiền có thể giải toả"
        assertThat(TransactionFormScreen.BALANCE_LABELS.indexOf("Số tiền có thể giải toả"))
                .isLessThan(TransactionFormScreen.BALANCE_LABELS.indexOf("Số dư khả dụng"));
        // "Số dư tiền" (Nộp tiền phái sinh) must be tried before its prefix "Số dư"
        assertThat(TransactionFormScreen.BALANCE_LABELS.indexOf("Số dư tiền"))
                .isLessThan(TransactionFormScreen.BALANCE_LABELS.indexOf("Số dư"));
    }
}
