package vn.bsc.automation.tests.menu;

import com.fasterxml.jackson.databind.JsonNode;
import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import vn.bsc.automation.base.MenuSequenceBaseTest;
import vn.bsc.automation.core.config.Platform;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.data.TestDataReader;
import vn.bsc.automation.screens.AssetScreen;
import vn.bsc.automation.screens.FundCertificateScreen;
import vn.bsc.automation.screens.HotlineScreen;
import vn.bsc.automation.screens.MenuItem;
import vn.bsc.automation.screens.MenuScreen;
import vn.bsc.automation.screens.NetworkScreen;
import vn.bsc.automation.screens.components.ExternalBrowser;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The menu entries that are neither transactions nor plain account screens (surveyed 25/11/2026): "Tài sản",
 * "Thông tin phần mềm", "Tổng đài" (hotline list - numbers NEVER tapped), the entries that open a web page outside
 * the app, "Mạng lưới" and "Chứng chỉ quỹ". READ-ONLY. Expectations: testdata/menu_screens.json.
 */
@Epic("BSC Mobile Trading")
@Feature("Menu - Tài sản / Hỗ trợ / Thông tin phần mềm / Chứng chỉ quỹ (chỉ xem)")
public class MenuOtherItemsTest extends MenuSequenceBaseTest {

    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_STOCK;
    }

    private static final Duration LOAD = Duration.ofSeconds(10);

    private static JsonNode data() {
        return TestDataReader.read("menu_screens.json");
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }

    private static void open(MenuItem item) {
        MenuScreen menu = new MenuScreen();
        menu.waitUntilLoaded();
        menu.open(item);
    }

    @Test(groups = {"regression", "readonly"}, priority = 1)
    @Severity(SeverityLevel.CRITICAL)
    @Description("TC_ACC_08 - Menu > Tài sản: mở tab Tài sản của Giao dịch, đủ các chỉ tiêu và đều có số")
    public void assetTabShowsFigures() {
        open(MenuItem.TAI_SAN);
        AssetScreen asset = new AssetScreen();
        assertThat(asset.isDisplayed(LOAD)).as("[TC_ACC_08] Mở tab Tài sản của màn Giao dịch").isTrue();
        AllureUtils.attachScreenshot("Tài sản");
        SoftAssertions soft = new SoftAssertions();
        for (String f : strings(data().get("assetFigures"))) {
            if ("Thặng dư ký quỹ".equals(f) && !asset.isMarginSubAccount()) {
                continue; // margin sub-accounts only
            }
            String value = asset.figure(f);
            soft.assertThat(value).as("[TC_ACC_08] \"%s\" có số (đọc được: '%s')", f, value).matches(".*[0-9].*");
        }
        soft.assertAll();
    }

    @Test(groups = {"regression", "readonly"}, priority = 2)
    @Severity(SeverityLevel.MINOR)
    @Description("TC_INFO_04 - Menu > Thông tin phần mềm: hiện dòng phiên bản dạng Version x.y.z")
    public void softwareVersionShown() {
        MenuScreen menu = new MenuScreen();
        menu.waitUntilLoaded();
        menu.open(MenuItem.THONG_TIN_PHAN_MEM);
        Optional<String> version = menu.versionText();
        AllureUtils.attachScreenshot("Thông tin phần mềm");
        version.ifPresent(v -> Allure.addAttachment("Phiên bản", v));
        assertThat(version).as("[TC_INFO_04] Có dòng \"Version x.y.z\" sau khi bấm Thông tin phần mềm").isPresent();
    }

    @Test(groups = {"regression", "readonly"}, priority = 3)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_HELP_01 - Menu > Hỗ trợ > Tổng đài: danh sách hotline Miền Bắc / Miền Nam (KHÔNG bấm số - bấm số mới gọi thật)")
    public void hotlineListShown() {
        open(MenuItem.TONG_DAI);
        HotlineScreen hotline = new HotlineScreen();
        assertThat(hotline.isDisplayed(LOAD)).as("[TC_HELP_01] Mở màn Tổng đài").isTrue();
        AllureUtils.attachScreenshot("Tổng đài");
        JsonNode spec = data().get("hotline");
        SoftAssertions soft = new SoftAssertions();
        for (String label : strings(spec.get("labels"))) {
            soft.assertThat(hotline.hotlines()).as("[TC_HELP_01] Có %s", label).anyMatch(h -> h.startsWith(label));
        }
        soft.assertThat(hotline.phoneNumbers()).as("[TC_HELP_01] Số hotline dạng (0xx) xxxx xxxx")
                .hasSizeGreaterThanOrEqualTo(spec.get("minNumbers").asInt());
        soft.assertAll();
        Allure.addAttachment("Ghi chú", "Không bấm vào số hotline: bấm số sẽ gọi thật");
    }

    @DataProvider(name = "external")
    public Object[][] external() {
        List<Object[]> rows = new ArrayList<>();
        data().get("external").forEach(e -> rows.add(new Object[]{e.get("id").asText(),
                MenuItem.valueOf(e.get("menuItem").asText())}));
        return rows.toArray(new Object[0][]);
    }

    @Test(groups = {"regression", "readonly"}, dataProvider = "external", priority = 4)
    @Severity(SeverityLevel.MINOR)
    @Description("TC_HELP / TC_FEEDBACK - Mục mở trang web ngoài app: Android chọn Chrome / iOS Safari hoặc trình duyệt"
            + " trong app, trang tải được, quay lại app (không gửi gì)")
    public void externalEntryOpensWebPage(String id, MenuItem item) {
        open(item);
        ExternalBrowser.Page page;
        try {
            page = ExternalBrowser.awaitPage(id);
            String opened = page.url().isBlank() ? page.packageName() : page.url();
            AllureUtils.attachScreenshot(id + " - " + item.label + " (" + opened + ")");
            Allure.addAttachment("Trang đã mở", opened);
        } finally {
            ExternalBrowser.backToApp(); // never leave the browser in front (iOS: the next test would stop safely)
        }
        String browser = Platform.ios() ? "Safari / trình duyệt trong app" : "Chrome";
        SoftAssertions soft = new SoftAssertions();
        if (!Platform.ios()) { // iOS may show the page in an in-app browser without leaving the app
            soft.assertThat(page.leftApp()).as("[%s] %s mở ra ngoài app", id, item.label).isTrue();
        }
        soft.assertThat(page.inBrowser()).as("[%s] %s mở được bằng %s (đang mở: %s)", id, item.label, browser,
                page.packageName()).isTrue();
        soft.assertThat(page.url()).as("[%s] %s: %s đã tải trang", id, item.label, browser).isNotBlank();
        soft.assertThat(page.errorPage()).as("[%s] %s: trang web không báo lỗi (%s)", id, item.label, page.url()).isFalse();
        soft.assertAll();
    }

    @Test(groups = {"regression", "readonly"}, priority = 5)
    @Severity(SeverityLevel.MINOR)
    @Description("TC_HELP_05 - Menu > Hỗ trợ > Mạng lưới: mở bản đồ mạng lưới; hỏi quyền vị trí thì từ chối")
    public void networkOpens() {
        open(MenuItem.MANG_LUOI);
        NetworkScreen network = new NetworkScreen();
        String front = network.frontPackage();
        AllureUtils.attachScreenshot("Mạng lưới (" + front + ")");
        boolean asked = network.denyLocationIfAsked();
        Allure.addAttachment("Quyền vị trí", asked ? "Được hỏi - đã từ chối" : "Không hỏi");
        assertThat(network.isDisplayed(LOAD)).as("[TC_HELP_05] Màn Mạng lưới hiển thị (sau khi xử lý quyền vị trí)").isTrue();
    }

    @Test(groups = {"regression", "readonly"}, priority = 6)
    @Severity(SeverityLevel.NORMAL)
    @Description("TC_CCQ_01 - Menu > Chứng chỉ quỹ: mở phân hệ CCQ, đủ các mục; mỗi loại quỹ có danh sách quỹ (chỉ xem)")
    public void fundCertificatesOpen() {
        open(MenuItem.CHUNG_CHI_QUY);
        FundCertificateScreen ccq = new FundCertificateScreen();
        assertThat(ccq.isDisplayed(LOAD)).as("[TC_CCQ_01] Mở phân hệ Chứng chỉ quỹ").isTrue();
        AllureUtils.attachScreenshot("Chứng chỉ quỹ");
        JsonNode spec = data().get("fundCertificates");
        SoftAssertions soft = new SoftAssertions();
        for (String label : strings(spec.get("labels"))) {
            soft.assertThat(ccq.hasLine(label)).as("[TC_CCQ_01] có \"%s\"", label).isTrue();
        }
        for (String type : strings(spec.get("fundTypes"))) {
            FundCertificateScreen.FundList list = ccq.openFundType(type);
            AllureUtils.attachScreenshot("Chứng chỉ quỹ - " + type + " (" + list.countLine() + ")");
            soft.assertThat(list.empty()).as("[TC_CCQ_01] %s có danh sách quỹ (%s)", type, list.countLine()).isFalse();
        }
        soft.assertAll();
    }
}
