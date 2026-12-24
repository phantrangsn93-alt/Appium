package vn.bsc.automation.tests.excel;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.testng.SkipException;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.data.OrderCase;

/**
 * Lệnh phái sinh on their OWN account (.env DERIVATIVE_USERNAME / DERIVATIVE_PASSWORD / DERIVATIVE_ORDER_PIN,
 * sub-account DERIVATIVE_SUBACCOUNT_PHAISINH): the derivative rows of orders.csv / order_actions.csv (PS_*), same
 * checks as {@link ExcelOrderTest}. Without DERIVATIVE_USERNAME the class is skipped and ExcelOrderTest keeps the
 * derivative rows on the stock account.
 */
@Epic("Kịch bản Excel - sau khi update App")
@Feature("Kiểm tra Lệnh - Phái sinh")
@Test(singleThreaded = true)
public class DerivativeOrderTest extends ExcelOrderTest {

    @Override
    protected String accountProfile() {
        return AppConfig.PROFILE_DERIVATIVE;
    }

    /** Runs before the login: no derivative account or no enabled derivative row -> skip without logging in. */
    @Override
    @BeforeClass(alwaysRun = true)
    public void login() {
        if (!separateDerivativeAccount()) {
            throw new SkipException("Chưa cấu hình tài khoản phái sinh (DERIVATIVE_USERNAME) - lệnh phái sinh chạy trong ExcelOrderTest");
        }
        boolean any = OrderCase.load(ConfigReader.get("orders.file", "testdata/orders.csv")).stream()
                .anyMatch(c -> c.enabled() && "DERIVATIVE".equals(c.exchange()));
        if (!any) {
            throw new SkipException("orders.csv không có dòng phái sinh nào bật (PS_*: enabled=true)");
        }
        super.login();
    }

    @Override
    protected boolean accepts(OrderCase c) {
        return "DERIVATIVE".equals(c.exchange());
    }
}
