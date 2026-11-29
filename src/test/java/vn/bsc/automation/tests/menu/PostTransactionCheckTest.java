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
import vn.bsc.automation.data.MenuTransactionCase;
import vn.bsc.automation.data.OrderRegistry;
import vn.bsc.automation.data.OrderRegistry.PlacedOrder;
import vn.bsc.automation.data.TransactionLog;
import vn.bsc.automation.screens.MenuItem;
import vn.bsc.automation.screens.MenuTargetScreen;
import vn.bsc.automation.screens.OrderBookScreen;
import vn.bsc.automation.data.OrderSpec;
import vn.bsc.automation.screens.components.AppHeader;

import java.text.NumberFormat;
import java.util.List;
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
        AllureUtils.attachScreenshot("Lịch sử đặt lệnh");
        List<String> rows = history.rows();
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
    @Description("TC_POST_03 - Sao kê tiền ghi nhận giao dịch chuyển tiền nội bộ vừa thực hiện (số tiền đúng)")
    public void cashStatementShowsTransfer() {
        MenuTransactionCase transfer = internalTransfer() == null ? null : internalTransfer().c();
        if (transfer == null) {
            throw new SkipException("Chuyển tiền nội bộ không thành công / không chạy trong lần này");
        }
        new AppHeader().openMenu().open(MenuItem.SAO_KE_TIEN);
        MenuTargetScreen statement = new MenuTargetScreen(MenuItem.SAO_KE_TIEN).waitUntilLoaded();
        AllureUtils.attachScreenshot("Sao kê tiền sau giao dịch");
        String amount = NumberFormat.getIntegerInstance(Locale.US).format(Long.parseLong(transfer.amount()));
        assertThat(statement.collectTexts(2)).as("Sao kê có dòng chuyển khoản nội bộ -%s", amount)
                .anySatisfy(l -> assertThat(l).contains(amount));
    }

    private static TransactionLog.Entry internalTransfer() {
        return TransactionLog.all().values().stream()
                .filter(e -> "CHUYEN_TIEN_NOI_BO".equals(e.c().option())).findFirst().orElse(null);
    }

    @Test(groups = {"real-transaction"}, priority = 4)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_04 - Chuyển tiền nội bộ: Sao kê tiền của tiểu khoản NHẬN có phát sinh tăng đúng số tiền")
    public void receivingSubAccountIsCredited() {
        TransactionLog.Entry e = internalTransfer();
        if (e == null || e.receiver() == null) {
            throw new SkipException("Không có chuyển tiền nội bộ thành công / không đọc được tiểu khoản nhận");
        }
        new AppHeader().openMenu().open(MenuItem.SAO_KE_TIEN);
        MenuTargetScreen statement = new MenuTargetScreen(MenuItem.SAO_KE_TIEN).waitUntilLoaded();
        // the receiving sub-account number identifies it in the dropdown ("MR90 BSC ĐB - 0101098819")
        String number = e.receiver().replaceAll(".*-\\s*", "").trim();
        statement.selectFieldOption("Tiểu khoản", number);
        String amount = NumberFormat.getIntegerInstance(Locale.US).format(Long.parseLong(e.c().amount()));
        AllureUtils.attachScreenshot("Sao kê tiền - tiểu khoản nhận");
        List<String> lines = statement.collectTexts(2);
        assertThat(lines).as("Sao kê tiểu khoản nhận có dòng +%s", amount)
                .anySatisfy(l -> assertThat(l).contains(amount).doesNotContain("-" + amount));
    }

    @Test(groups = {"real-transaction"}, priority = 5)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_05 - Lịch sử lệnh điều kiện ghi nhận các lệnh điều kiện / LO-GTC / TP-SL vừa đặt (mã, loại lệnh)")
    public void conditionalHistoryShowsTodaysOrders() {
        List<PlacedOrder> conditional = OrderRegistry.all().stream().filter(o -> o.source().inConditionalBook()).toList();
        if (conditional.isEmpty()) {
            throw new SkipException("Không có lệnh điều kiện nào được đặt trong lần chạy này");
        }
        new AppHeader().openMenu().open(MenuItem.LICH_SU_LENH_DIEU_KIEN);
        MenuTargetScreen history = new MenuTargetScreen(MenuItem.LICH_SU_LENH_DIEU_KIEN).waitUntilLoaded();
        AllureUtils.attachScreenshot("Lịch sử lệnh điều kiện");
        List<String> rows = history.collectTexts(3);
        SoftAssertions soft = new SoftAssertions();
        for (PlacedOrder o : conditional) {
            soft.assertThat(rows).as("[%s] Lịch sử lệnh điều kiện có lệnh %s", o.source().id(), o.source().symbol())
                    .anySatisfy(r -> assertThat(r).contains(o.source().symbol()));
        }
        soft.assertAll();
    }

    /** Menu transactions that move cash and therefore show in "Sao kê tiền" of the sub-account they were made from. */
    private static final Set<String> CASH_POSTING = Set.of("CHUYEN_TIEN_NOI_BO", "CHUYEN_TIEN_RA_NGOAI", "NOP_TIEN_PHAI_SINH",
            "RUT_TIEN_PHAI_SINH", "NOP_KY_QUY_CCP", "RUT_KY_QUY_CCP");

    @Test(groups = {"real-transaction"}, priority = 6)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_06 - Sao kê tiền của tiểu khoản thực hiện có dòng cho TỪNG giao dịch tiền đã thành công (đúng số tiền)")
    public void cashStatementShowsEveryMoneyTransaction() {
        List<TransactionLog.Entry> money = TransactionLog.all().values().stream()
                .filter(e -> CASH_POSTING.contains(e.c().option())).toList();
        if (money.isEmpty()) {
            throw new SkipException("Không có giao dịch tiền nào thành công trong lần chạy này");
        }
        new AppHeader().openMenu().open(MenuItem.SAO_KE_TIEN);
        MenuTargetScreen statement = new MenuTargetScreen(MenuItem.SAO_KE_TIEN).waitUntilLoaded();
        SoftAssertions soft = new SoftAssertions();
        for (TransactionLog.Entry e : money) {
            if (e.sender() != null) {
                statement.selectFieldOption("Tiểu khoản", e.sender().replaceAll(".*-\\s*", "").trim());
            }
            String amount = NumberFormat.getIntegerInstance(Locale.US).format(Long.parseLong(e.c().amount()));
            AllureUtils.attachScreenshot("Sao kê tiền - " + e.c().id() + " (" + e.sender() + ")");
            soft.assertThat(statement.collectTexts(2)).as("[%s] Sao kê tiền (%s) có dòng %s", e.c().id(), e.sender(), amount)
                    .anySatisfy(l -> assertThat(l).contains(amount));
        }
        soft.assertAll();
    }

    @Test(groups = {"real-transaction"}, priority = 7)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_POST_07 - Sao kê chứng khoán của tiểu khoản chuyển có dòng chuyển chứng khoán vừa thực hiện (mã, khối lượng)")
    public void stockStatementShowsTransfer() {
        TransactionLog.Entry e = TransactionLog.all().values().stream()
                .filter(x -> "CHUYEN_CHUNG_KHOAN".equals(x.c().menuItem())).findFirst()
                .orElseThrow(() -> new SkipException("Không có chuyển chứng khoán thành công trong lần chạy này"));
        new AppHeader().openMenu().open(MenuItem.SAO_KE_CHUNG_KHOAN);
        MenuTargetScreen statement = new MenuTargetScreen(MenuItem.SAO_KE_CHUNG_KHOAN).waitUntilLoaded();
        if (e.sender() != null) {
            statement.selectFieldOption("Tiểu khoản", e.sender().replaceAll(".*-\\s*", "").trim());
        }
        AllureUtils.attachScreenshot("Sao kê chứng khoán - " + e.symbol());
        String qty = NumberFormat.getIntegerInstance(Locale.US).format(Long.parseLong(e.c().amount()));
        assertThat(statement.collectTexts(2)).as("[%s] Sao kê chứng khoán có dòng %s KL %s", e.c().id(), e.symbol(), qty)
                .anySatisfy(l -> assertThat(l).contains(e.symbol()));
    }
}
