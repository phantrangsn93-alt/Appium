package vn.bsc.automation.tests.broker;

import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.testng.annotations.Test;
import vn.bsc.automation.base.BaseTest;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.flows.BrokerFlow;
import vn.bsc.automation.flows.LoginFlow.AppState;
import vn.bsc.automation.screens.LoginScreen;
import vn.bsc.automation.screens.components.BottomNavBar;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Môi giới: đăng nhập tài khoản MG (giống Excel No.1 của KH) và chọn tài khoản KH để giao dịch.
 * Account / password / PIN: BROKER_USERNAME / BROKER_PASSWORD / BROKER_ORDER_PIN, customer: BROKER_CUSTOMER_ACCOUNT.
 */
@Epic("Môi giới")
@Feature("Đăng nhập Môi giới - chọn khách hàng")
public class BrokerLoginTest extends BaseTest {

    static {
        BrokerFlow.activateProfile();
    }

    private final BrokerFlow broker = new BrokerFlow();

    @Test(priority = 1, groups = {"broker", "manual-input"})
    @Severity(SeverityLevel.BLOCKER)
    @Description("""
            MG01 - Đăng nhập tài khoản Môi giới
            1. Mở app BSC Smart Invest (đang đăng nhập tài khoản khác thì đăng xuất)
            2. Menu -> Đăng nhập -> Đăng nhập bằng tài khoản khác
            3. Nhập username/password Môi giới (BROKER_USERNAME/BROKER_PASSWORD; trống = người kiểm thử nhập tay)
            4. Chạm Đăng nhập
            Expected: Đăng nhập thành công, vào màn hình chính, không còn ở màn đăng nhập""")
    public void mg01_loginBroker() {
        broker.loginAsBroker();

        assertThat(new BottomNavBar().isDisplayed()).as("Vào màn hình chính").isTrue();
        assertThat(loginFlow.detectState()).as("Trạng thái đăng nhập").isEqualTo(AppState.LOGGED_IN);
        assertThat(new LoginScreen().isDisplayed(Duration.ofSeconds(1))).as("Không còn ở màn đăng nhập").isFalse();
    }

    @Test(priority = 2, dependsOnMethods = "mg01_loginBroker", groups = {"broker", "manual-input"})
    @Severity(SeverityLevel.BLOCKER)
    @Description("""
            MG02 - Chọn tài khoản khách hàng để giao dịch
            1. Sau khi đăng nhập MG, mở danh sách khách hàng
            2. Tìm tài khoản KH (BROKER_CUSTOMER_ACCOUNT)
            3. Chọn tài khoản trong danh sách
            Expected: Header hiển thị "Tên KH - Mã TK" của khách hàng đã chọn""")
    public void mg02_selectCustomer() {
        broker.selectCustomer();

        assertThat(broker.showsCustomer())
                .as("Header hiển thị tài khoản KH %s (đang hiện: %s)", AppConfig.brokerCustomerAccount(), broker.safeHeader())
                .isTrue();
        assertThat(broker.safeHeader()).as("Header dạng \"Tên - Mã TK\"").matches("(?s).+ - [0-9]{3}C[0-9A-Z]+.*");
    }
}
