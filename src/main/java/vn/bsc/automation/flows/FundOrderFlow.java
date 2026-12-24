package vn.bsc.automation.flows;

import io.qameta.allure.Allure;
import io.qameta.allure.Step;
import org.testng.SkipException;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.data.FundOrderCase;
import vn.bsc.automation.data.FundOrderCase.Side;
import vn.bsc.automation.screens.FundCertificateScreen;
import vn.bsc.automation.screens.MenuItem;
import vn.bsc.automation.screens.components.AppHeader;
import vn.bsc.automation.screens.components.BottomNavBar;
import vn.bsc.automation.core.driver.DeviceActions;

import java.time.Duration;
import vn.bsc.automation.screens.fund.FundOrderScreen;

/** Menu > Chứng chỉ quỹ > order form, filled from a {@link FundOrderCase} (nothing is sent here). */
public class FundOrderFlow {

    @Step("Menu > Chứng chỉ quỹ")
    public FundCertificateScreen openModule() {
        // CCQ sub-pages (Sao kê, Lịch sử lệnh, Gợi ý...) have no "CCQ mở" header: go back until the module or the app
        for (int i = 0; i < 4 && !FundCertificateScreen.inModule() && !new BottomNavBar().isDisplayed(Duration.ofSeconds(1)); i++) {
            DeviceActions.back();
        }
        if (FundCertificateScreen.inModule()) {
            // stay on the current CCQ page: the bottom tabs (Sổ lệnh / Đặt lệnh / Tiện ích / Tài sản) work from any
            // of them - only callers that need the fund list go to Trang chủ (home())
            return new FundCertificateScreen();
        }
        new AppHeader().openMenu().open(MenuItem.CHUNG_CHI_QUY);
        return new FundCertificateScreen().waitUntilLoaded();
    }

    /**
     * Opens the order form for the case and fills it:
     * <ul>
     *   <li>BUY: fund detail > Mua; periodic switch / Chu kỳ / Lặp vào (quarterly: Tháng thứ + Ngày); payment;
     *       sub-account; amount (MIN = the fund's minimum)</li>
     *   <li>SELL: CCQ "Đặt lệnh" tab > Bán > held fund > quantity (MIN / ALL / number)</li>
     *   <li>SWITCH: CCQ "Đặt lệnh" tab > Chuyển đổi > fund to sell + fund to buy > quantity</li>
     * </ul>
     * then the referral code (row value, else fund.referral.code). A fund not held for SELL / SWITCH -> SkipException.
     */
    @Step("Điền form CCQ: {c}")
    public FundOrderScreen fill(FundOrderCase c) {
        FundOrderScreen form = switch (c.side()) {
            case BUY -> fillBuy(c);
            case SELL -> fillSell(c);
            case SWITCH -> fillSwitch(c);
        };
        String referral = c.effectiveReferral();
        if (!referral.isEmpty()) {
            Allure.parameter("Mã người giới thiệu", referral);
            form.enterReferral(referral);
        } else if (c.side() != Side.SELL && !form.referralCode().isEmpty()) {
            throw new AssertionError("Mã người giới thiệu phải trống nhưng có \"" + form.referralCode() + "\"");
        }
        return form;
    }

    /** Module home (Trang chủ tab, empty search): for the fund list / search / Gợi ý checks and picking a fund. */
    public FundCertificateScreen home() {
        return openModule().home();
    }

    /**
     * Buy form of {@code fund}: REUSES the form already open on that fund (consecutive cases on the same fund, e.g. the
     * 4 periodic cycles, only change the fields), otherwise module home > fund > Mua.
     */
    public FundOrderScreen buyForm(String fund) {
        FundOrderScreen open = new FundOrderScreen();
        if (open.isDisplayed(Duration.ofSeconds(1)) && open.side() == Side.BUY && fund.equals(open.fundCode())) {
            return open;
        }
        return home().buy(fund);
    }

    private FundOrderScreen fillBuy(FundOrderCase c) {
        FundOrderScreen form = buyForm(c.fund());
        form.setPeriodic(c.periodic());
        if (c.periodic()) {
            form.select(FundOrderScreen.CYCLE, c.cycle());
            if (FundOrderCase.QUARTERLY.equals(c.cycle())) {
                form.selectQuarter(c.repeatOn(), c.repeatDay());
            } else if (c.repeatOn() != null) {
                form.select(FundOrderScreen.REPEAT_ON, c.repeatOn());
            }
        } else {
            form.selectPayment(c.payment());
        }
        if (c.payment() == FundOrderCase.Payment.TKCK && c.subAccount() != null) {
            form.select(FundOrderScreen.SUB_ACCOUNT, c.subAccount());
        }
        WaitUtils.condition(() -> form.minimumAmount().isPresent(), java.time.Duration.ofSeconds(15)); // "Tối thiểu -" while loading
        long min = form.minimumAmount().orElseThrow(() -> new AssertionError("Form không hiển thị số tiền tối thiểu"));
        long amount = c.usesMinimum() ? min : c.amount();
        Allure.parameter("Số tiền tối thiểu", min);
        Allure.parameter("Số tiền đặt", amount);
        return form.enterAmount(amount);
    }

    private FundOrderScreen fillSell(FundOrderCase c) {
        FundOrderScreen form = openModule().orderForm().selectSide(Side.SELL);
        if (!form.pickFund(FundOrderScreen.PICK_FUND, c.fund())) {
            throw new SkipException("Tài khoản không nắm giữ " + c.fund() + " (danh sách bán: \"Không tìm thấy mã CCQ\")");
        }
        return enterQuantity(form, c);
    }

    private FundOrderScreen fillSwitch(FundOrderCase c) {
        FundOrderScreen form = openModule().orderForm().selectSide(Side.SWITCH);
        if (!form.pickFund(FundOrderScreen.PICK_SWITCH_FROM, c.fund())) {
            throw new SkipException("Tài khoản không nắm giữ " + c.fund() + " để chuyển đổi");
        }
        if (!form.pickFund(FundOrderScreen.PICK_SWITCH_TO, c.toFund())) {
            throw new AssertionError("Không chuyển đổi được sang " + c.toFund() + " (không có trong danh sách mã mua chuyển đổi)");
        }
        return enterQuantity(form, c);
    }

    private FundOrderScreen enterQuantity(FundOrderScreen form, FundOrderCase c) {
        form.availableQuantity().ifPresent(q -> Allure.parameter("SL khả dụng", q));
        form.minimumQuantity().ifPresent(q -> Allure.parameter("SL tối thiểu", q));
        if (form.availableQuantity().orElse(0d) <= 0) {
            throw new SkipException(c.fund() + ": SL khả dụng = 0 - không " + c.side().label.toLowerCase() + " được");
        }
        return form.enterQuantity(c.quantity());
    }
}
