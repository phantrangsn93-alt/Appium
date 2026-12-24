package vn.bsc.automation.tests.menu;

import com.fasterxml.jackson.databind.JsonNode;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.SkipException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import vn.bsc.automation.base.MenuSequenceBaseTest;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.data.TestDataReader;
import vn.bsc.automation.screens.MenuItem;
import vn.bsc.automation.screens.MenuScreen;
import vn.bsc.automation.screens.MenuTargetScreen;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Menu transactions that need something on the account first (a right to buy, an open CW IPO, a voucher, an order
 * waiting for confirmation, a framework loan contract): the screen opens with its fields / columns, and the list
 * decides the outcome - empty: SKIP with the live reason; data: SKIP asking for a survey of the registration form.
 * READ-ONLY - nothing is ever submitted. Data: testdata/menu_screens.json ("screenChecks").
 */
@Epic("BSC Mobile Trading")
@Feature("Menu - giao dịch cần điều kiện (kiểm tra màn, chỉ xem)")
public class MenuScreenCheckTest extends MenuSequenceBaseTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_STOCK;
    }

    @DataProvider(name = "screens")
    public Object[][] screens() {
        List<Object[]> rows = new ArrayList<>();
        TestDataReader.read("menu_screens.json").get("screenChecks")
                .forEach(s -> rows.add(new Object[]{s.get("id").asText(), s.get("menuItem").asText(), s}));
        return rows.toArray(new Object[0][]);
    }

    @Test(groups = {"regression", "readonly"}, dataProvider = "screens")
    @Severity(SeverityLevel.NORMAL)
    @Description("TX09 / TX11-TX14 - Màn giao dịch cần điều kiện: đủ trường / cột; danh sách trống => SKIP kèm lý do thực tế")
    public void conditionalTransactionScreen(String id, String menuItem, JsonNode spec) {
        MenuItem item = MenuItem.valueOf(menuItem);
        MenuScreen menu = new MenuScreen();
        menu.waitUntilLoaded();
        menu.open(item);
        MenuTargetScreen screen = new MenuTargetScreen(spec.get("title").asText());
        screen.waitUntilLoaded();
        WaitUtils.pause(Duration.ofSeconds(2)); // the list loads after the title
        AllureUtils.attachScreenshot(id + " - " + item.label);

        SoftAssertions soft = new SoftAssertions();
        spec.get("labels").forEach(l -> soft.assertThat(screen.hasLine(l.asText()))
                .as("[%s] Màn %s có \"%s\"", id, item.label, l.asText()).isTrue());
        soft.assertAll();

        int rows = 0;
        if (spec.get("tabs").isEmpty()) {
            rows = screen.rowsBelow(spec.get("header").asText());
        } else {
            for (JsonNode tab : spec.get("tabs")) {
                rows += screen.rowsUnderTab(tab.asText());
                AllureUtils.attachScreenshot(id + " - tab " + tab.asText());
            }
        }
        if (rows == 0) {
            throw new SkipException(spec.get("emptyReason").asText() + " (kiểm tra lúc chạy " + LocalTime.now().withNano(0) + ")");
        }
        throw new SkipException("Có " + rows + " dòng dữ liệu trên màn " + item.label
                + " - cần khảo sát form đăng ký để bật giao dịch thật (xem ảnh chụp)");
    }
}
