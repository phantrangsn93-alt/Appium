package vn.bsc.automation.tests.market;

import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.openqa.selenium.Point;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.driver.DriverFactory;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.GestureUtils;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.LabelScreen;
import vn.bsc.automation.screens.fund.FundScreen;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Thị trường / Bảng giá checks of "Testcase mặc định APP" (surveyed on Android UAT 17/12/2026):
 * No.31 NAV on Tổng quan, No.28 pull-to-refresh and background -> foreground, No.25 watchlist add / duplicate / delete
 * (a test watchlist is created and always deleted).
 */
@Epic("BSC Mobile Trading")
@Feature("Thị trường / Bảng giá - kiểm tra bổ sung")
public class MarketCheckTest extends LoggedInBaseTest {

    /** Non-CCQ areas run on the cơ sở account (STOCK_*); the CCQ account is used by the CCQ tests only. */
    @Override
    protected String accountProfile() {
        return vn.bsc.automation.core.config.AppConfig.PROFILE_STOCK;
    }

    private static final String NAV = "Tài sản ròng (NAV)";

    private static LabelScreen overview() {
        new vn.bsc.automation.screens.components.BottomNavBar()
                .open(vn.bsc.automation.screens.components.BottomNavBar.Item.MARKET);
        LabelScreen s = new LabelScreen("Tổng quan");
        s.await("Tổng quan", Duration.ofSeconds(15));
        return s;
    }

    /** Text of the NAV value node (left of the refresh icon, right of the NAV label). */
    private static String navValue(LabelScreen s) {
        UiNode label = s.findStarting(NAV).orElseThrow(() -> new AssertionError("Không thấy dòng " + NAV));
        return s.all().stream().filter(n -> n != label && Math.abs(n.centerY() - label.centerY()) <= 40
                        && n.x() >= label.x() + label.width() - 5 && !LabelScreen.linesOf(n).isEmpty())
                .map(n -> LabelScreen.linesOf(n).get(0)).findFirst().orElse("");
    }

    // ------------------------------------------------------------------ No.31

    @Test(priority = 1, groups = {"market", "readonly"})
    @Severity(SeverityLevel.CRITICAL)
    @Description("""
            No.31 - Tổng quan: Tài sản ròng (NAV)
            1. Thị trường > Tổng quan: quan sát NAV (sau khi tải / bấm làm mới)
            Expected: NAV hiển thị số, không để trống '------'
            2. Bấm dòng NAV
            Expected: bottom sheet NAV từng tiểu khoản; tổng bằng NAV trên Tổng quan""")
    public void overviewNav() {
        LabelScreen s = overview();
        WaitUtils.condition(() -> navValue(s).matches(".*\\d.*"), Duration.ofSeconds(15));
        String nav = navValue(s);
        Allure.parameter("NAV Tổng quan", nav);
        AllureUtils.attachScreenshot("NAV Tổng quan");
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(nav).as("NAV hiển thị số (không phải '------')").matches(".*\\d.*");
        s.tap(s.findStarting(NAV).orElseThrow());
        UiNode title = s.await(NAV, Duration.ofSeconds(10));
        WaitUtils.pause(Duration.ofSeconds(3));
        List<List<String>> rows = s.all().stream().filter(n -> n.y() > title.y() && n != title)
                .map(LabelScreen::linesOf).filter(l -> l.size() >= 2 && l.stream().anyMatch(x -> x.matches("[-+0-9,.]+"))).toList();
        AllureUtils.attachScreenshot("Bottom sheet NAV");
        Allure.addAttachment("NAV theo tiểu khoản", rows.toString());
        soft.assertThat(rows).as("Bottom sheet hiển thị NAV từng tiểu khoản").isNotEmpty();
        if (!rows.isEmpty() && nav.matches(".*\\d.*")) {
            long sum = rows.stream().mapToLong(l -> l.stream().filter(x -> x.matches("[-+0-9,.]+")).findFirst()
                    .map(FundScreen::amountOf).orElse(0L)).sum();
            soft.assertThat(sum).as("Tổng NAV tiểu khoản = NAV Tổng quan").isEqualTo(FundScreen.amountOf(nav));
        }
        DeviceActions.back();
        soft.assertAll();
    }

    // ------------------------------------------------------------------ No.28

    @Test(priority = 2, groups = {"market", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.28 - Làm mới / realtime
            1. Kéo xuống để làm mới Tổng quan
            Expected: dữ liệu chỉ số vẫn hiển thị (tải lại), không lỗi
            2. Đưa app xuống nền ~10 giây rồi mở lại
            Expected: quay lại đúng màn, dữ liệu chỉ số có giá trị (đồng bộ lại)""")
    public void refreshAndForeground() {
        LabelScreen s = overview();
        SoftAssertions soft = new SoftAssertions();
        var size = DeviceActions.windowSize();
        GestureUtils.swipe(new Point(size.width / 2, (int) (size.height * 0.3)),
                new Point(size.width / 2, (int) (size.height * 0.75)), Duration.ofMillis(500));
        WaitUtils.pause(Duration.ofSeconds(3));
        soft.assertThat(indexCards(s)).as("Sau khi kéo làm mới: thẻ chỉ số có dữ liệu").isNotEmpty();
        String before = String.join("|", indexCards(s));
        DeviceActions.runAppInBackground(Duration.ofSeconds(10));
        DriverFactory.ensureAppInForeground();
        WaitUtils.pause(Duration.ofSeconds(3));
        List<String> after = indexCards(s);
        Allure.addAttachment("Chỉ số trước / sau khi mở lại", before + "\n" + String.join("|", after));
        soft.assertThat(after).as("Sau khi mở lại từ nền: thẻ chỉ số có dữ liệu").isNotEmpty();
        soft.assertThat(s.find("Tổng quan").isPresent() || s.findStarting("Tổng quan").isPresent())
                .as("Quay lại đúng màn Tổng quan").isTrue();
        soft.assertAll();
    }

    private static List<String> indexCards(LabelScreen s) {
        return s.all().stream().map(LabelScreen::linesOf)
                .filter(l -> l.size() >= 3 && l.get(0).matches("VN ?INDEX|VN30|HNX ?INDEX|HNX30|UPCOM ?INDEX")
                        && l.get(1).matches("[0-9,]+\\.\\d+"))
                .map(l -> l.get(0) + " " + l.get(1)).toList();
    }

    // ------------------------------------------------------------------ No.25

    @Test(priority = 3, groups = {"priceboard"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.25 - Danh mục yêu thích (tạo danh mục test rồi xoá)
            1. Bảng giá > '+' > Thêm danh mục mới: tên rỗng > Xác nhận
            Expected: "Tên danh mục không được để trống"
            2. Tên AUTOTEST_hhmmss > Xác nhận
            Expected: "Thêm danh mục thành công", danh mục được chọn trên Bảng giá
            3. Thêm lại cùng tên
            Expected: báo trùng tên, không tạo thêm
            4. '+' > Xoá danh mục > Xóa
            Expected: "Xoá danh mục thành công", danh mục không còn""")
    public void watchlistAddDuplicateDelete() {
        new vn.bsc.automation.screens.components.BottomNavBar()
                .open(vn.bsc.automation.screens.components.BottomNavBar.Item.PRICE_BOARD);
        LabelScreen s = new LabelScreen("A-Z");
        s.await("A-Z", Duration.ofSeconds(15));
        String name = "AUTOTEST_" + LocalTime.now().format(DateTimeFormatter.ofPattern("HHmmss"));
        Allure.parameter("Tên danh mục test", name);
        SoftAssertions soft = new SoftAssertions();
        boolean created = false;
        try {
            openAdd(s);
            s.tapLabel("Xác nhận");
            soft.assertThat(LabelScreen.dialogMessage(Duration.ofSeconds(5))).as("Tên rỗng")
                    .contains("Tên danh mục không được để trống");
            typeName(s, name);
            s.tapLabel("Xác nhận");
            Optional<String> added = LabelScreen.dialogMessage(Duration.ofSeconds(8));
            created = added.map(m -> m.contains("thành công")).orElse(false);
            soft.assertThat(added).as("Thêm danh mục %s", name).contains("Thêm danh mục thành công");
            WaitUtils.condition(() -> s.find(name).isPresent(), Duration.ofSeconds(8));
            soft.assertThat(s.find(name)).as("Danh mục %s được chọn trên Bảng giá", name).isPresent();

            openAdd(s);
            typeName(s, name);
            s.tapLabel("Xác nhận");
            Optional<String> dup = LabelScreen.dialogMessage(Duration.ofSeconds(8));
            Allure.parameter("Thông báo trùng tên", dup.orElse("(không có)"));
            if (dup.map(m -> m.contains("thành công")).orElse(false)) {
                soft.fail("Tên trùng '%s' vẫn tạo được danh mục thứ hai (sẽ xoá)", name);
                deleteSelected(s); // the duplicate
            } else {
                soft.assertThat(dup).as("Tên trùng bị báo lỗi").isPresent();
                if (s.find("Thêm danh mục mới").isPresent()) {
                    DeviceActions.back();
                }
            }
        } finally {
            if (created) {
                selectList(s, name);
                deleteSelected(s);
                soft.assertThat(s.find(name)).as("Danh mục %s đã xoá", name).isEmpty();
            }
        }
        soft.assertAll();
    }

    /** "+" left of the list chips (unlabelled) > "Thêm danh mục mới". */
    private static void openAdd(LabelScreen s) {
        tapPlus(s);
        s.tapLabel("Thêm danh mục mới");
        s.await("Xác nhận", Duration.ofSeconds(8));
    }

    private static void tapPlus(LabelScreen s) {
        UiNode chip = s.all().stream().filter(n -> n.y() < 500 && n.y() > 200 && n.x() > 100 && n.x() < 300
                && !LabelScreen.linesOf(n).isEmpty()).findFirst()
                .orElseThrow(() -> new AssertionError("Không thấy danh mục đang chọn trên Bảng giá"));
        s.tapXY(chip.x() / 2, chip.centerY());
        s.await("Thao tác", Duration.ofSeconds(8));
    }

    /** ASCII only: W3C key events cannot type Vietnamese letters. */
    private static void typeName(LabelScreen s, String name) {
        UiNode field = s.all().stream().filter(n -> n.className().endsWith("EditText")).findFirst()
                .orElseThrow(() -> new AssertionError("Không thấy ô tên danh mục"));
        s.typeInto(field, name);
    }

    private static void selectList(LabelScreen s, String name) {
        if (s.find(name).filter(n -> n.y() < 500).isPresent()) {
            return;
        }
        UiNode chip = s.all().stream().filter(n -> n.y() < 500 && n.y() > 200 && n.x() > 100 && n.x() < 300).findFirst().orElseThrow();
        s.tap(chip);
        UiNode item = s.await(name, Duration.ofSeconds(8));
        s.tap(item);
        WaitUtils.pause(Duration.ofSeconds(2));
    }

    private static void deleteSelected(LabelScreen s) {
        tapPlus(s);
        s.tapLabel("Xoá danh mục");
        s.tapLabel("Xóa");
        Optional<String> msg = LabelScreen.dialogMessage(Duration.ofSeconds(8));
        Allure.addAttachment("Xoá danh mục test", msg.orElse("(không có thông báo)"));
        WaitUtils.pause(Duration.ofSeconds(1));
    }
}
