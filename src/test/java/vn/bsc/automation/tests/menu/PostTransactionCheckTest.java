package vn.bsc.automation.tests.menu;

import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.SkipException;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.data.OrderRegistry;
import vn.bsc.automation.data.OrderRegistry.PlacedOrder;
import vn.bsc.automation.data.TransactionLog;
import vn.bsc.automation.screens.MenuItem;
import vn.bsc.automation.screens.MenuTargetScreen;
import vn.bsc.automation.screens.OrderBookScreen;
import vn.bsc.automation.screens.StatementScreen;
import vn.bsc.automation.data.OrderSpec;
import vn.bsc.automation.screens.components.AppHeader;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import vn.bsc.automation.core.utils.WaitUtils;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import vn.bsc.automation.data.OrderCase;

/**
 * Last step of the TRANSACTION suite: after the orders and the menu transactions of this run, the order book
 * holds no live test order and the history / statement screens show what was done. Read-only.
 */
@Epic("BSC Mobile Trading")
@Feature("Giao dịch - đối chiếu sau giao dịch")
public class PostTransactionCheckTest extends LoggedInBaseTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_STOCK;
    }

    @Test(groups = {"real-transaction"}, priority = 1)
    @Severity(SeverityLevel.CRITICAL)
    @Description("TC_POST_01 - Sổ lệnh không còn lệnh nào do test tạo đang chờ khớp / chờ kích hoạt")
    public void noLiveTestOrderLeft() {
        List<PlacedOrder> placed = OrderRegistry.all();
        if (placed.isEmpty()) {
            throw new SkipException("Lần chạy này không đặt lệnh nào");
        }
        OrderBookScreen book = navigator.openTrading().openOrderBook();
        SoftAssertions soft = new SoftAssertions();
        for (PlacedOrder o : placed) {
            OrderSpec spec = OrderSpec.of(o);
            soft.assertThat(book.count(spec, OrderBookScreen.placedStatus(spec)))
                    .as("[%s] %s còn đang chờ trên Sổ lệnh", o.source().id(), spec).isZero();
        }
        AllureUtils.attachScreenshot("Sổ lệnh sau giao dịch");
        soft.assertThat(OrderRegistry.pending()).as("Lệnh test chưa huỷ").isEmpty();
        soft.assertAll();
    }

    @Test(groups = {"real-transaction"}, priority = 2)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_02 - Lịch sử đặt lệnh ghi nhận các lệnh thường vừa đặt (mã, M/B) với đúng trạng thái: Đã sửa / Đã huỷ")
    public void orderHistoryShowsTodaysOrders() {
        List<PlacedOrder> normal = OrderRegistry.all().stream().filter(o -> !o.source().inConditionalBook()).toList();
        if (normal.isEmpty()) {
            throw new SkipException("Không có lệnh thường nào được đặt trong lần chạy này");
        }
        new AppHeader().openMenu().open(MenuItem.LICH_SU_DAT_LENH);
        MenuTargetScreen history = new MenuTargetScreen(MenuItem.LICH_SU_DAT_LENH).waitUntilLoaded();
        // the list loads after the screen (12/12/2026 iOS: read under the spinner -> header row only). Default date =
        // the trading date (weekend orders belong to the next trading day): keep it.
        List<List<String>> got = new java.util.ArrayList<>(List.of(List.of()));
        WaitUtils.condition(() -> {
            got.set(0, history.rows());
            return got.get(0).stream().anyMatch(r -> r.matches("(?s)^[A-Z0-9]{3,12}\\b.*") && !r.startsWith("Mã CK"));
        }, Duration.ofSeconds(20));
        AllureUtils.attachScreenshot("Lịch sử đặt lệnh");
        List<String> rows = got.get(0);
        SoftAssertions soft = new SoftAssertions();
        for (PlacedOrder o : normal) {
            String qty = NumberFormat.getIntegerInstance(Locale.US).format(o.source().quantity());
            String side = o.source().side() == OrderCase.Side.BUY ? "Mua" : "Bán";
            soft.assertThat(rows).as("[%s] Lịch sử có lệnh %s %s", o.source().id(), side, o.source().symbol())
                    .anySatisfy(r -> assertThat(r).startsWith(o.source().symbol()).containsIgnoringCase(side));
            String id = o.source().id();
            if (OrderRegistry.isModified(id)) {
                soft.assertThat(rows).as("[%s] Lịch sử: lệnh %s %s có trạng thái \"Đã sửa\"", id, side, o.source().symbol())
                        .anySatisfy(r -> assertThat(Locators.nfc(r)).startsWith(o.source().symbol()).containsIgnoringCase("sửa"));
            }
            if (OrderRegistry.isClosed(id)) {
                soft.assertThat(rows).as("[%s] Lịch sử: lệnh %s %s KL %s có trạng thái \"Đã huỷ\"", id, side, o.source().symbol(), qty)
                        .anySatisfy(r -> assertThat(Locators.nfc(r)).startsWith(o.source().symbol()).contains(qty)
                                .matches("(?is).*(huỷ|hủy).*"));
            }
        }
        soft.assertAll();
    }

    @Test(groups = {"real-transaction"}, priority = 3)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_03 - Sao kê tiền (1 tháng) của tiểu khoản chuyển có dòng chuyển tiền nội bộ vừa thực hiện: ngày giao dịch, -số tiền")
    public void cashStatementShowsTransfer() {
        TransactionLog.Entry e = internalTransfer();
        if (e == null) {
            throw new SkipException("Chuyển tiền nội bộ không được thực hiện trong lần này (app không báo thành công)");
        }
        StatementScreen s = statementOneMonth(MenuItem.SAO_KE_TIEN, e.sender());
        AllureUtils.attachScreenshot("Sao kê tiền 1 tháng - " + e.c().id());
        long amount = Long.parseLong(e.c().amount());
        assertThat(postings(s, e.date(), -amount, KEYWORDS.get(e.c().option())))
                .as("[%s] Sao kê tiền (%s, %s – %s) có dòng %s ngày giao dịch", e.c().id(), e.sender(), s.fromDate(), s.toDate(), -amount)
                .isNotEmpty();
    }

    private static TransactionLog.Entry internalTransfer() {
        return TransactionLog.all().values().stream()
                .filter(e -> "CHUYEN_TIEN_NOI_BO".equals(e.c().option())).findFirst().orElse(null);
    }

    @Test(groups = {"real-transaction"}, priority = 4)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_04 - Chuyển tiền nội bộ: Sao kê tiền (1 tháng) của tiểu khoản NHẬN có dòng +số tiền ngày giao dịch")
    public void receivingSubAccountIsCredited() {
        TransactionLog.Entry e = internalTransfer();
        if (e == null || e.receiver() == null) {
            throw new SkipException("Không có chuyển tiền nội bộ thành công / không đọc được tiểu khoản nhận");
        }
        StatementScreen s = statementOneMonth(MenuItem.SAO_KE_TIEN, e.receiver());
        AllureUtils.attachScreenshot("Sao kê tiền 1 tháng - tiểu khoản nhận " + e.receiver());
        long amount = Long.parseLong(e.c().amount());
        assertThat(postings(s, e.date(), amount, null))
                .as("[%s] Sao kê tiểu khoản nhận (%s) có dòng +%s ngày giao dịch", e.c().id(), e.receiver(), amount).isNotEmpty();
    }

    /** Menu items whose description is known in "Sao kê" (row text is truncated, so only its beginning). */
    private static final Map<String, String> KEYWORDS = Map.of(
            "CHUYEN_TIEN_NOI_BO", "Chuyển khoản nội bộ", "CHUYEN_TIEN_RA_NGOAI", "Chuyển khoản ra ngoài",
            "NOP_TIEN_PHAI_SINH", "Nộp tiền vào TK phái sinh", "RUT_TIEN_PHAI_SINH", "Rút tiền từ TK phái sinh",
            "CHUYEN_CHUNG_KHOAN", "Chuyển khoản CK");

    /**
     * Opens a statement, selects the sub-account (when known) and sets "Từ ngày" 1 month back (owner 06/12/2026).
     */
    private static StatementScreen statementOneMonth(MenuItem item, String subAccount) {
        new AppHeader().openMenu().open(item);
        StatementScreen s = new StatementScreen(item);
        s.waitUntilLoaded();
        return oneMonth(s, subAccount);
    }

    /** Same statement screen: switch the sub-account (when known) and set the 1-month range again. */
    private static StatementScreen oneMonth(StatementScreen s, String subAccount) {
        if (subAccount != null) {
            s.selectFieldOption("Tiểu khoản", subAccount.replaceAll(".*-\\s*", "").trim());
        }
        s.setFrom(s.toDate().minusMonths(1));
        return s;
    }

    /**
     * Rows posted for a transaction made on {@code madeOn}: dated from that day up to the statement's business day
     * (06/12/2026 Sunday evening posted as 07/12), with exactly {@code signedAmount} and, when given, a description
     * starting with {@code keyword}. Newest rows come first; scrolls down at most twice so several transactions of
     * one run are all read.
     */
    private static List<List<String>> postings(StatementScreen s, LocalDate madeOn, long signedAmount, String keyword) {
        LocalDate last = s.toDate().isBefore(madeOn) ? madeOn : s.toDate();
        java.util.Set<List<String>> rows = new java.util.LinkedHashSet<>(s.rowsOnScreen());
        int scrolled = 0;
        for (; scrolled < 2 && rows.size() >= 6; scrolled++) { // a full screen: more rows may follow
            vn.bsc.automation.core.utils.GestureUtils.scrollDown();
            if (!rows.addAll(s.rowsOnScreen())) {
                scrolled++;
                break; // end of the list
            }
        }
        for (int i = 0; i < scrolled; i++) { // back to the filters (the next entry switches the sub-account)
            vn.bsc.automation.core.utils.GestureUtils.scrollUp();
        }
        return rows.stream().filter(r -> {
            LocalDate d = LocalDate.parse(r.get(0), StatementScreen.DMY);
            if (d.isBefore(madeOn) || d.isAfter(last)) {
                return false;
            }
            BigDecimal a;
            try {
                a = StatementScreen.amount(r.get(r.size() - 1));
            } catch (AssertionError ignored) {
                return false;
            }
            return a.longValue() == signedAmount
                    && (keyword == null || r.stream().anyMatch(x -> Locators.nfc(x).startsWith(Locators.nfc(keyword))));
        }).toList();
    }

    @Test(groups = {"real-transaction"}, priority = 5)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_05 - Lịch sử lệnh điều kiện: lệnh điều kiện đặt hôm nay chỉ có từ ngày làm việc tiếp theo (BA 06/12/2026)")
    public void conditionalHistoryShowsTodaysOrders() {
        List<PlacedOrder> conditional = OrderRegistry.all().stream().filter(o -> o.source().inConditionalBook()).toList();
        if (conditional.isEmpty()) {
            throw new SkipException("Không có lệnh điều kiện nào được đặt trong lần chạy này");
        }
        new AppHeader().openMenu().open(MenuItem.LICH_SU_LENH_DIEU_KIEN);
        new MenuTargetScreen(MenuItem.LICH_SU_LENH_DIEU_KIEN).waitUntilLoaded();
        AllureUtils.attachScreenshot("Lịch sử lệnh điều kiện");
        throw new SkipException("Lệnh điều kiện đặt hôm nay (" + conditional.size() + " lệnh: "
                + conditional.stream().map(o -> o.source().id()).toList()
                + ") chỉ có trong Lịch sử lệnh điều kiện từ ngày làm việc tiếp theo - đối chiếu ở lần chạy sau");
    }

    /** Menu transactions that move cash and therefore show in "Sao kê tiền" of the sub-account they were made from. */
    private static final Set<String> CASH_POSTING = Set.of("CHUYEN_TIEN_NOI_BO", "CHUYEN_TIEN_RA_NGOAI", "NOP_TIEN_PHAI_SINH",
            "RUT_TIEN_PHAI_SINH", "NOP_KY_QUY_CCP", "RUT_KY_QUY_CCP");
    /** Cash coming IN to the sub-account the transaction was made from (others are debits). */
    private static final Set<String> CREDIT = Set.of("RUT_TIEN_PHAI_SINH", "RUT_KY_QUY_CCP");

    @Test(groups = {"real-transaction"}, priority = 6)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_06 - Sao kê tiền (1 tháng) của tiểu khoản thực hiện có dòng cho TỪNG giao dịch tiền app báo thành công (ngày giao dịch, số tiền +/-)")
    public void cashStatementShowsEveryMoneyTransaction() {
        List<TransactionLog.Entry> money = TransactionLog.all().values().stream()
                .filter(e -> CASH_POSTING.contains(e.c().option())).toList();
        if (money.isEmpty()) {
            throw new SkipException("Không có giao dịch tiền nào thành công trong lần chạy này");
        }
        SoftAssertions soft = new SoftAssertions();
        StatementScreen s = null;
        for (TransactionLog.Entry e : money) {
            s = s == null ? statementOneMonth(MenuItem.SAO_KE_TIEN, e.sender()) : oneMonth(s, e.sender());
            long amount = Long.parseLong(e.c().amount());
            long signed = CREDIT.contains(e.c().option()) ? amount : -amount;
            AllureUtils.attachScreenshot("Sao kê tiền 1 tháng - " + e.c().id() + " (" + e.sender() + ")");
            soft.assertThat(postings(s, e.date(), signed, KEYWORDS.get(e.c().option())))
                    .as("[%s] Sao kê tiền (%s, %s – %s) có dòng %s%s ngày giao dịch", e.c().id(), e.sender(),
                            s.fromDate(), s.toDate(), signed > 0 ? "+" : "", signed)
                    .isNotEmpty();
        }
        soft.assertAll();
    }

    @Test(groups = {"real-transaction"}, priority = 7)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_07 - Sao kê chứng khoán (1 tháng) của tiểu khoản chuyển có dòng chuyển chứng khoán vừa thực hiện (ngày giao dịch, -KL)")
    public void stockStatementShowsTransfer() {
        TransactionLog.Entry e = TransactionLog.all().values().stream()
                .filter(x -> "CHUYEN_CHUNG_KHOAN".equals(x.c().menuItem())).findFirst()
                .orElseThrow(() -> new SkipException("Không có chuyển chứng khoán thành công trong lần chạy này"));
        StatementScreen s = statementOneMonth(MenuItem.SAO_KE_CHUNG_KHOAN, e.sender());
        // rows are truncated ("Chuyển khoản CK nội bộ - 0001090626 (O…") and do not show the symbol: filter by it
        s.selectFieldOption("Mã CK", e.symbol());
        AllureUtils.attachScreenshot("Sao kê chứng khoán 1 tháng - " + e.symbol());
        long qty = Long.parseLong(e.c().amount());
        assertThat(postings(s, e.date(), -qty, KEYWORDS.get("CHUYEN_CHUNG_KHOAN")))
                .as("[%s] Sao kê chứng khoán (%s, %s – %s) có dòng chuyển %s KL -%s ngày giao dịch", e.c().id(), e.sender(),
                        s.fromDate(), s.toDate(), e.symbol(), qty)
                .isNotEmpty();
    }
}
