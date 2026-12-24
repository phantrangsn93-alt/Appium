package vn.bsc.automation.tests.menu;

import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.testng.SkipException;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.data.MenuTransactionCase;
import vn.bsc.automation.data.MenuTransactionRules;
import vn.bsc.automation.flows.OrderFlow;
import vn.bsc.automation.flows.OrderResultReader;
import vn.bsc.automation.flows.OrderFlow.Outcome;
import vn.bsc.automation.screens.MenuItem;
import vn.bsc.automation.screens.MenuScreen;
import vn.bsc.automation.screens.SheetOption;
import vn.bsc.automation.screens.TransactionFormScreen;
import vn.bsc.automation.screens.components.ActionSheet;
import vn.bsc.automation.screens.components.AlertDialog;
import vn.bsc.automation.screens.components.AppHeader;

import vn.bsc.automation.core.utils.WaitUtils;
import java.time.Duration;
import java.util.List;
import java.time.LocalTime;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.data.TransactionLog;
import vn.bsc.automation.screens.components.BottomNavBar;

/**
 * REAL money / securities transactions from the right menu, data-driven by testdata/menu_transactions.csv,
 * executed top -> bottom WITHOUT going back to the main screen: after each transaction the test only goes back
 * to the menu (the group stays expanded) and opens the next item.
 * Requires order.submit.enabled=true (UAT). System errors ("Lỗi hệ thống", E_SYSTEM_ERROR) are failures.
 */
@Epic("BSC Mobile Trading")
@Feature("Giao dịch trong Menu")
@Test(singleThreaded = true)
public class MenuTransactionTest extends LoggedInBaseTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_STOCK;
    }

    private final OrderFlow resultReader = new OrderFlow();

    @Override
    protected boolean keepScreenBetweenTests() {
        return true;
    }

    @DataProvider(name = "tx")
    public Object[][] tx() {
        // menu.tx.file: e.g. config-prod uses menu_transactions_prod.csv (10,000 VND)
        String file = ConfigReader.get("menu.tx.file", "testdata/menu_transactions.csv");
        String include = ConfigReader.get("menu.tx.include", ".*"); // regex on id
        // disabled rows (UAT: TX09, TX11-14) are screen checks of MenuScreenCheckTest - not run here, so the report
        // does not list them twice as SKIP
        return MenuTransactionCase.load(file).stream().filter(MenuTransactionCase::enabled)
                .filter(c -> c.id().matches(include))
                .map(c -> new Object[]{c}).toArray(Object[][]::new);
    }

    /** Ensure the menu is open: from a sub-screen go back (max 3), from the main screen open it once. */
    @BeforeMethod(alwaysRun = true)
    public void toMenu() {
        MenuScreen menu = new MenuScreen();
        AlertDialog dialog = new AlertDialog();
        for (int i = 0; i < 4 && !menu.isDisplayed(Duration.ofSeconds(1)); i++) {
            if (dialog.isShown(Duration.ofMillis(300)) && dialog.hasButton(AlertDialog.BTN_CLOSE)) {
                dialog.close();
                continue;
            }
            if (new BottomNavBar().isDisplayed(Duration.ofSeconds(1))) {
                new AppHeader().openMenu();
                return;
            }
            menu.pressBack();
        }
    }

    @Test(dataProvider = "tx", groups = {"menu", "real-transaction"})
    @Description("Giao dịch trong Menu theo testdata/menu_transactions.csv")
    public void menuTransaction(MenuTransactionCase c) {
        if (!AppConfig.orderSubmitEnabled()) {
            throw new SkipException("Giao dịch thật đang khoá (order.submit.enabled=false)");
        }
        TransactionFormScreen form = openForm(c);
        Allure.addAttachment("Form", c.toString());
        AllureUtils.attachScreenshot("Form " + c.id());
        prepare(form, c, true);
        String symbol = isStock(c) ? form.pickHeldSymbol(null) : null; // a symbol the sending sub-account holds
        if (symbol != null) {
            Allure.addAttachment("Mã chứng khoán", symbol);
        }
        // never send a transaction whose effect cannot be checked afterwards
        Map.Entry<String, Long> before = balance(form, c, symbol);
        if (before == null) {
            AllureUtils.attachScreenshot(c.id() + " - không đọc được số dư");
        }
        assertThat(before).as("[%s] Đọc được số dư trên form trước giao dịch (nhãn: %s) - chưa gửi giao dịch",
                c.id(), TransactionFormScreen.BALANCE_LABELS).isNotNull();
        Allure.addAttachment(before.getKey() + " (trước)", String.format("%,d", before.getValue()));
        String sender = form.firstFieldValue("Tiểu khoản chuyển", "Tiểu khoản", "Từ tiểu khoản", "Tài khoản giao dịch");
        String receiver = "CHUYEN_TIEN_NOI_BO".equals(c.option())
                ? form.firstFieldValue("Tiểu khoản nhận", "Tiểu khoản đích", "Đến tiểu khoản", "Tiểu khoản chuyển đến") : null;

        form.typeAmount(c.amount());
        form.submit();
        Outcome out = resultReader.readResult(null);
        Allure.addAttachment("Kết quả", out.message());
        if (out.success()) {
            // log every transaction the app ACCEPTED, even one the rules expected to be refused (06/12/2026: TX01
            // succeeded after 19:00 -> FAIL here, but it moved real money and must still be found in the statement)
            TransactionLog.succeeded(c, receiver, sender, symbol);
        }

        if (expectedRefusal(c, before, out)) {
            return; // the app refused as it should (owner rules 25/11/2026)
        }
        assertThat(OrderResultReader.isSystemError(out.message())).as("[%s] Lỗi hệ thống: %s", c.id(), out.message()).isFalse();
        assertThat(out.success()).as("[%s] Giao dịch thành công. Hệ thống trả: '%s'", c.id(), out.message()).isTrue();
        // logged above (statements checked by PostTransactionCheckTest)
        checkBalanceMoved(c, before, symbol);
    }

    // ---------------------------------------------------------------- form preparation and balances

    private static boolean isStock(MenuTransactionCase c) {
        return "CHUYEN_CHUNG_KHOAN".equals(c.menuItem());
    }

    /** Beneficiary and sub-accounts of the form ({@code receiving}: also the receiving sub-account). */
    private static void prepare(TransactionFormScreen form, MenuTransactionCase c, boolean receiving) {
        if ("CHUYEN_TIEN_RA_NGOAI".equals(c.option())) {
            // beneficiary account is a dropdown (not pre-filled): pick the first registered account
            form.selectFirstOptionIfEmpty("Số tài khoản ngân hàng");
        }
        // sending / receiving sub-accounts from config (empty = the form's defaults)
        selectConfigured(form, "menu.tx.from.subaccount", FROM_LABELS);
        if (isStock(c)) {
            // BA 12/12/2026: stock transfer FROM a sub-account that holds stock (MR90_BSC held none -> TX10 failed)
            selectConfigured(form, "menu.tx.stock.from.subaccount", FROM_LABELS);
        }
        if (receiving && ("CHUYEN_TIEN_NOI_BO".equals(c.option()) || isStock(c))) {
            String key = isStock(c) && ConfigReader.get("menu.tx.stock.to.subaccount") != null
                    ? "menu.tx.stock.to.subaccount" : "menu.tx.to.subaccount";
            selectConfigured(form, key, "Tiểu khoản nhận", "Tiểu khoản đích", "Đến tiểu khoản");
        }
        if (BIDV.contains(c.option())) {
            // Phong / giải toả tiền BIDV: on the ordinary sub-account (others: "Trạng thái corebank ... không hợp lệ")
            selectValue(form, ConfigReader.get("menu.tx.bidv.subaccount", "Thường"), BIDV_LABELS);
        }
    }

    /** What the transaction takes from: the form's balance, or the transferable quantity of {@code symbol}. */
    private static Map.Entry<String, Long> balance(TransactionFormScreen form, MenuTransactionCase c, String symbol) {
        if (!isStock(c)) {
            return form.sourceBalance();
        }
        Long q = form.transferableQuantity();
        return q == null ? null : Map.entry("Khối lượng có thể chuyển " + symbol, q);
    }

    /** Re-opens the form after a successful transaction: the balance moved by the amount (more with a fee). */
    private void checkBalanceMoved(MenuTransactionCase c, Map.Entry<String, Long> before, String symbol) {
        backToMenu();
        toMenu();
        TransactionFormScreen again = openForm(c);
        prepare(again, c, false);
        if (symbol != null) {
            again.pickHeldSymbol(symbol);
        }
        // the form loads its balances a moment after the sub-account is picked (TX08 12/12/2026: read 2 s after the
        // pick -> nothing yet, while the screenshot right after showed "Số tiền có thể giải toả 35,359")
        String key = before.getKey();
        List<Map.Entry<String, Long>> read = new java.util.ArrayList<>(java.util.Collections.singletonList(null));
        WaitUtils.condition(() -> {
            read.set(0, balance(again, c, symbol));
            return read.get(0) != null && read.get(0).getKey().equals(key);
        }, Duration.ofSeconds(10));
        Map.Entry<String, Long> after = read.get(0);
        long amount = Long.parseLong(c.amount());
        AllureUtils.attachScreenshot(c.id() + " - form sau giao dịch");
        Allure.addAttachment(before.getKey() + " (trước -> sau)", String.format("%,d -> %s", before.getValue(),
                after == null ? "?" : String.format("%,d", after.getValue())));
        assertThat(after).as("[%s] Đọc được \"%s\" sau giao dịch", c.id(), before.getKey()).isNotNull();
        long decrease = before.getValue() - after.getValue();
        if (isStock(c) || EXACT.contains(c.option())) {
            assertThat(decrease).as("[%s] \"%s\" giảm đúng %,d (trước %,d, sau %,d)", c.id(), before.getKey(),
                    amount, before.getValue(), after.getValue()).isEqualTo(amount);
        } else {
            assertThat(decrease).as("[%s] \"%s\" giảm ít nhất %,d - có thể kèm phí (trước %,d, sau %,d)", c.id(),
                    before.getKey(), amount, before.getValue(), after.getValue()).isGreaterThanOrEqualTo(amount);
        }
        backToMenu();
        toMenu();
    }

    // ---------------------------------------------------------------- expected refusals (owner rules 25/11/2026)

    /**
     * True when a REFUSAL is the correct answer ({@link MenuTransactionRules}), after asserting it was that refusal.
     */
    private static boolean expectedRefusal(MenuTransactionCase c, Map.Entry<String, Long> before, Outcome out) {
        MenuTransactionRules rules = new MenuTransactionRules(Long.parseLong(ConfigReader.get("menu.tx.ccp.min", "500000")),
                LocalTime.parse(ConfigReader.get("menu.tx.transfer.cutoff", "19:00")));
        long amount = Long.parseLong(c.amount());
        MenuTransactionRules.Expected expected = rules.expected(c.menuItem(), c.option(), amount, before.getValue(), LocalTime.now());
        String rule = switch (expected) {
            case CCP_BELOW_FEE -> String.format("Nộp ký quỹ CCP %,d < %,d phải báo số tiền phải lớn hơn phí và VAT",
                    amount, rules.ccpMinimum());
            case OUT_OF_HOURS -> "Sau " + rules.transferCutoff() + " chuyển tiền phải báo ngoài giờ giao dịch";
            case INSUFFICIENT -> String.format("Số tiền %,d > %s %,d: app phải báo không đủ tiền / vượt mức tối đa",
                    amount, before.getKey(), before.getValue());
            case SUCCESS -> null;
        };
        if (rule == null) {
            return false;
        }
        assertThat(out.success()).as("[%s] %s, nhưng giao dịch vẫn thành công: '%s'", c.id(), rule, out.message()).isFalse();
        assertThat(expected.matches(out.message())).as("[%s] %s. Hệ thống trả: '%s'", c.id(), rule, out.message()).isTrue();
        Allure.addAttachment("Kết luận", "App chặn đúng - " + rule + ": " + out.message());
        return true;
    }

    private static final String[] FROM_LABELS = {"Tiểu khoản chuyển", "Tiểu khoản", "Từ tiểu khoản"};
    private static final String[] BIDV_LABELS = {"Tiểu khoản", "Tiểu khoản chuyển", "Từ tiểu khoản", "Tài khoản"};
    private static final Set<String> BIDV = Set.of("PHONG_TOA_TIEN", "GIAI_TOA_TIEN");

    /** Transactions between the customer's own accounts: no fee, the balance moves by exactly the amount. */
    private static final Set<String> EXACT = Set.of("CHUYEN_TIEN_NOI_BO", "NOP_TIEN_PHAI_SINH", "RUT_TIEN_PHAI_SINH",
            "PHONG_TOA_TIEN", "GIAI_TOA_TIEN");

    /** Picks the configured sub-account (config key {@code key}; empty = keep the form's default). */
    private static void selectConfigured(TransactionFormScreen form, String key, String... labels) {
        String wanted = ConfigReader.get(key);
        if (wanted != null && !wanted.isBlank()) {
            selectValue(form, wanted, labels);
        }
    }

    /** Picks {@code wanted} (name or number of a sub-account) in the first of these fields present on the form. */
    private static void selectValue(TransactionFormScreen form, String wanted, String... labels) {
        for (String label : labels) {
            if (form.firstFieldValue(label) != null) {
                if (!form.fieldValue(label).contains(wanted.trim())) {
                    form.selectFieldOption(label, wanted.trim());
                }
                return;
            }
        }
        throw new AssertionError("Không thấy trường tiểu khoản (" + String.join(" / ", labels) + ") để chọn " + wanted);
    }

    /** Menu (already open) -> item -> option of its bottom sheet -> the transaction form. */
    private TransactionFormScreen openForm(MenuTransactionCase c) {
        MenuItem item = MenuItem.valueOf(c.menuItem());
        MenuScreen menu = new MenuScreen().waitUntilLoaded();
        menu.open(item);
        TransactionFormScreen form;
        if (!c.option().isBlank()) {
            SheetOption opt = SheetOption.valueOf(c.option());
            ActionSheet sheet = new ActionSheet();
            sheet.waitUntilLoaded();
            sheet.choose(opt.label);
            form = new TransactionFormScreen(opt);
        } else {
            form = new TransactionFormScreen(item.title);
        }
        form.waitUntilLoaded();
        return form;
    }

    /** Back to the MENU only (not the main screen), ready for the next transaction. */
    @AfterMethod(alwaysRun = true)
    public void backToMenu() {
        try {
            toMenu();
        } catch (Exception | AssertionError ignored) {
            // next test's @BeforeMethod retries
        }
    }
}
