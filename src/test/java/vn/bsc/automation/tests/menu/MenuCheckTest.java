package vn.bsc.automation.tests.menu;

import io.qameta.allure.Allure;
import io.qameta.allure.Description;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.assertj.core.api.SoftAssertions;
import org.testng.annotations.Test;
import vn.bsc.automation.base.LoggedInBaseTest;
import vn.bsc.automation.core.config.AppConfig;
import vn.bsc.automation.core.config.ConfigReader;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.AllureUtils;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;
import vn.bsc.automation.screens.LabelScreen;
import vn.bsc.automation.screens.MenuItem;
import vn.bsc.automation.screens.components.AppHeader;

import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;


/**
 * Menu checks of "Testcase mặc định APP" that change nothing (surveyed on Android UAT 17/12/2026):
 * No.110 Xác nhận lệnh Online filters, No.112 Tra cứu danh mục ký quỹ exceptions, No.124 Thiết bị đã xác minh,
 * No.119 Thông tin cá nhân validation (wrong email is refused, nothing saved).
 */
@Epic("BSC Mobile Trading")
@Feature("Menu - Tiện ích / Bảo mật / Cài đặt (kiểm tra, không lưu)")
public class MenuCheckTest extends LoggedInBaseTest {

    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Override
    protected String accountProfile() {
        return AppConfig.PROFILE_STOCK;
    }

    private static LabelScreen open(MenuItem item, String title) {
        new AppHeader().openMenu().open(item);
        LabelScreen s = new LabelScreen(title);
        s.await(title, Duration.ofSeconds(15));
        return s;
    }

    // ------------------------------------------------------------------ No.110

    @Test(priority = 1, groups = {"menu", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.110 - Xác nhận lệnh online: bộ lọc
            1. Menu > Tiện ích > Xác nhận lệnh Online
            Expected: lọc Tiểu khoản (Tất cả (Cơ sở) + từng tiểu khoản), Từ ngày <= Đến ngày, M/B
                      (Tất cả, Mua, Bán, Bán cầm cố, Huỷ mua, Huỷ bán...); cột Mã CK / Ngày GD / Giá / KL / M/B;
                      nút Xác nhận tất cả / Chọn lệnh
            2. Chọn từng loại M/B
            Expected: mọi dòng hiển thị đúng loại đã chọn (danh sách trống được chấp nhận)""")
    public void onlineConfirmationFilters() {
        LabelScreen s = open(MenuItem.XAC_NHAN_LENH_ONLINE, "Xác nhận lệnh Online");
        AllureUtils.attachScreenshot("Xác nhận lệnh Online");
        SoftAssertions soft = new SoftAssertions();
        List<String> lines = s.allLines();
        soft.assertThat(lines).as("Bộ lọc, cột, nút").contains("Tiểu khoản", "Từ ngày", "Đến ngày", "M/B", "Mã CK",
                "Ngày GD", "Giá", "KL", "Xác nhận tất cả", "Chọn lệnh");
        List<String> dates = lines.stream().filter(l -> l.matches("\\d{2}/\\d{2}/\\d{4}")).toList();
        soft.assertThat(dates).as("Từ ngày / Đến ngày").hasSizeGreaterThanOrEqualTo(2);
        if (dates.size() >= 2) {
            Allure.parameter("Khoảng ngày mặc định", dates.get(0) + " - " + dates.get(1));
            soft.assertThat(LocalDate.parse(dates.get(0), D)).as("Từ ngày <= Đến ngày")
                    .isBeforeOrEqualTo(LocalDate.parse(dates.get(1), D));
        }
        List<String> subAccounts = options(s, "Tiểu khoản");
        Allure.addAttachment("Lựa chọn Tiểu khoản", subAccounts.toString());
        soft.assertThat(subAccounts).as("Tiểu khoản: Tất cả + từng tiểu khoản").isNotEmpty()
                .anyMatch(o -> o.startsWith("Tất cả"));
        List<String> sides = options(s, "M/B");
        Allure.addAttachment("Lựa chọn M/B", sides.toString());
        soft.assertThat(sides).as("M/B").contains("Tất cả", "Mua", "Bán");
        for (String side : sides.stream().filter(o -> !o.equals("Tất cả")).toList()) {
            pick(s, "M/B", side);
            List<String> rows = rowSides(s);
            soft.assertThat(rows).as("Lọc M/B = %s: các dòng", side).allMatch(r -> r.equals(side));
        }
        pick(s, "M/B", "Tất cả");
        soft.assertAll();
    }

    /** Opens the dropdown "label | value", reads its options, closes it by picking the current value again. */
    private static List<String> options(LabelScreen s, String label) {
        UiNode row = filterRow(s, label);
        List<String> rowLines = LabelScreen.linesOf(row);
        String current = rowLines.size() > 1 ? rowLines.get(1) : "";
        int h = DeviceActions.windowSize().getHeight();
        java.util.function.Supplier<List<UiNode>> sheet = () -> s.all().stream()
                .filter(n -> n.y() > h * 0.4 && n.height() > 100 * h / 2160 && LabelScreen.linesOf(n).size() == 1
                        && !List.of("Đóng", "Xác nhận tất cả", "Chọn lệnh").contains(LabelScreen.linesOf(n).get(0)))
                .toList();
        for (int attempt = 0; attempt < 2 && sheet.get().isEmpty(); attempt++) {
            s.tap(row); // the previous sheet may still be closing: tap again when nothing opened
            WaitUtils.condition(() -> !sheet.get().isEmpty(), Duration.ofSeconds(4));
        }
        List<UiNode> opts = sheet.get();
        List<String> out = opts.stream().map(n -> LabelScreen.linesOf(n).get(0)).distinct().toList();
        // long lists have no "Đóng" (Back would leave the screen): pick the current value again
        opts.stream().filter(n -> LabelScreen.linesOf(n).get(0).equals(current)).findFirst()
                .or(() -> opts.stream().findFirst()).ifPresent(s::tap);
        WaitUtils.pause(Duration.ofMillis(800));
        return out;
    }

    private static void pick(LabelScreen s, String label, String option) {
        WaitUtils.pause(Duration.ofMillis(800)); // the previous sheet closes
        s.tap(filterRow(s, label));
        int h = DeviceActions.windowSize().getHeight();
        WaitUtils.condition(() -> s.all().stream().anyMatch(n -> n.y() > h * 0.4 && LabelScreen.linesOf(n).size() == 1
                && LabelScreen.linesOf(n).get(0).equals(option)), Duration.ofSeconds(5));
        s.all().stream().filter(n -> n.y() > h * 0.4 && LabelScreen.linesOf(n).size() == 1
                && LabelScreen.linesOf(n).get(0).equals(option)).findFirst().ifPresent(s::tap);
        WaitUtils.pause(Duration.ofSeconds(2));
    }

    /** M/B column of the result rows (last line of each row label). */
    private static List<String> rowSides(LabelScreen s) {
        int top = s.find("Mã CK").map(UiNode::y).orElse(0);
        return s.all().stream().filter(n -> n.y() > top + 40 && LabelScreen.linesOf(n).size() >= 4
                        && LabelScreen.linesOf(n).get(1).matches("\\d{2}/\\d{2}/\\d{4}"))
                .map(LabelScreen::linesOf).map(l -> l.get(l.size() - 1)).toList();
    }

    // ------------------------------------------------------------------ No.112

    @Test(priority = 2, groups = {"menu", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.112 - Tra cứu danh mục ký quỹ: ngoại lệ
            1. Mở màn, ô mã để trống
            Expected: hiển thị toàn bộ danh mục ký quỹ (Rổ CK, Mã CK, Tỷ lệ vay, Room còn lại)
            2. Nhập mã không thuộc rổ ký quỹ (margin.invalid.symbol, mặc định ZZZZ) > Tìm
            Expected: báo không có dữ liệu / mã không hợp lệ, không lỗi""")
    public void marginListExceptions() {
        LabelScreen s = open(MenuItem.TRA_CUU_DANH_MUC_KY_QUY, "Tra cứu danh mục ký quỹ");
        WaitUtils.pause(Duration.ofSeconds(3));
        AllureUtils.attachScreenshot("Tra cứu danh mục ký quỹ - để trống");
        long rows = s.all().stream().filter(n -> LabelScreen.linesOf(n).size() >= 3 && n.y() > 450).count();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(rows).as("Ô mã để trống: hiển thị toàn bộ danh mục ký quỹ").isPositive();
        UiNode field = s.all().stream().filter(n -> n.className().endsWith("EditText")).findFirst()
                .orElseThrow(() -> new AssertionError("Không thấy ô Nhập mã chứng khoán"));
        String bad = ConfigReader.get("margin.invalid.symbol", "ZZZZ");
        s.typeInto(field, bad);
        DeviceActions.keyboardDone();
        Optional<String> msg = LabelScreen.dialogMessage(Duration.ofSeconds(6));
        Allure.parameter("Thông báo mã " + bad, msg.orElse("(không có)"));
        boolean noRows = s.all().stream().noneMatch(n -> LabelScreen.linesOf(n).contains(bad) && LabelScreen.linesOf(n).size() >= 3);
        soft.assertThat(msg.isPresent() || noRows).as("Mã %s ngoài rổ: báo lỗi hoặc không có dữ liệu", bad).isTrue();
        soft.assertAll();
    }

    // ------------------------------------------------------------------ No.124

    @Test(priority = 3, groups = {"menu", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.124 - Thiết bị đã xác minh (chỉ xem, KHÔNG xoá)
            Expected: thiết bị hiện tại có nhãn "Đang sử dụng"; mỗi thiết bị có Xác minh gần nhất (giờ - ngày),
                      DeviceID, Kênh giao dịch""")
    public void verifiedDevices() {
        LabelScreen s = open(MenuItem.THIET_BI_DA_XAC_MINH, "Thiết bị đã xác minh");
        AllureUtils.attachScreenshot("Thiết bị đã xác minh");
        List<List<String>> cards = s.all().stream().map(LabelScreen::linesOf)
                .filter(l -> l.stream().anyMatch(x -> x.startsWith("Xác minh gần nhất"))).toList();
        Allure.addAttachment("Thiết bị", cards.toString());
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(cards).as("Có thiết bị đã xác minh").isNotEmpty();
        soft.assertThat(cards.stream().filter(c -> c.contains("Đang sử dụng")).count())
                .as("Đúng 1 thiết bị 'Đang sử dụng'").isEqualTo(1);
        for (List<String> c : cards) {
            String name = c.get(c.get(0).equals("Đang sử dụng") ? 1 : 0);
            soft.assertThat(c.stream().anyMatch(x -> x.matches("Xác minh gần nhất: \\d{2}:\\d{2}:\\d{2} - \\d{2}/\\d{2}/\\d{4}")))
                    .as("%s: Xác minh gần nhất (giờ - ngày)", name).isTrue();
            soft.assertThat(c.stream().anyMatch(x -> x.startsWith("DeviceID"))).as("%s: DeviceID", name).isTrue();
            soft.assertThat(c.stream().anyMatch(x -> x.startsWith("Kênh giao dịch"))).as("%s: Kênh giao dịch", name).isTrue();
        }
        cards.stream().filter(c -> c.contains("Đang sử dụng")).findFirst().ifPresent(c ->
                soft.assertThat(String.join(" ", c)).as("Thiết bị đang dùng: kênh theo nền tảng")
                        .containsIgnoringCase(vn.bsc.automation.core.config.Platform.ios() ? "IOS" : "Android"));
        soft.assertAll();
    }

    // ------------------------------------------------------------------ No.119

    @Test(priority = 4, groups = {"menu", "readonly"})
    @Severity(SeverityLevel.NORMAL)
    @Description("""
            No.119 - Thông tin cá nhân: validate (KHÔNG lưu)
            1. Cài đặt > Thông tin cá nhân > sửa Email: để trống > Xác nhận; nhập "abc" > Xác nhận
            Expected: "Trường dữ liệu không được để trống"; "Không đúng format email"; email không đổi""")
    public void personalInfoValidation() {
        LabelScreen s = open(MenuItem.THONG_TIN_CA_NHAN, "Thông tin cá nhân");
        scrollTo(s, "Email");
        WaitUtils.condition(() -> !rowValue(s, "Email").isEmpty(), Duration.ofSeconds(4)); // the page stops scrolling
        UiNode email = scrollTo(s, "Email");
        String before = rowValue(s, "Email");
        Allure.parameter("Email trước", before);
        int w = DeviceActions.windowSize().getWidth();
        s.tapXY(w - (int) (77 * w / 1080.0), email.centerY()); // pencil at the end of the row (unlabelled)
        LabelScreen edit = new LabelScreen("Chỉnh sửa thông tin cá nhân");
        edit.await("Chỉnh sửa thông tin cá nhân", Duration.ofSeconds(10));
        SoftAssertions soft = new SoftAssertions();
        edit.tapLabel("Xác nhận");
        soft.assertThat(LabelScreen.dialogMessage(Duration.ofSeconds(5))).as("Email trống")
                .contains("Trường dữ liệu không được để trống");
        UiNode field = edit.all().stream().filter(n -> n.className().endsWith("EditText")).findFirst()
                .orElseThrow(() -> new AssertionError("Không thấy ô Email mới"));
        edit.typeInto(field, "abc");
        edit.tapLabel("Xác nhận");
        soft.assertThat(LabelScreen.dialogMessage(Duration.ofSeconds(5))).as("Email sai định dạng")
                .contains("Không đúng format email");
        LabelScreen info = new LabelScreen("Thông tin cá nhân");
        for (int i = 0; i < 3 && info.find("Chỉnh sửa thông tin cá nhân").isPresent(); i++) {
            DeviceActions.back(); // the first Back may only close the keyboard
            WaitUtils.pause(Duration.ofSeconds(1));
        }
        scrollTo(info, "Email");
        WaitUtils.condition(() -> !rowValue(info, "Email").isEmpty(), Duration.ofSeconds(4));
        String after = rowValue(info, "Email");
        soft.assertThat(after).as("Email không đổi").isEqualTo(before);
        soft.assertAll();
    }

    /** Row label on a long page: scrolls down (up to 4 swipes) until it is on screen above the bottom 15%. */
    private static UiNode scrollTo(LabelScreen s, String label) {
        int h = DeviceActions.windowSize().getHeight();
        for (int i = 0; i < 5; i++) {
            Optional<UiNode> n = s.find(label).filter(x -> x.y() < h * 0.85);
            if (n.isPresent()) {
                return n.get();
            }
            vn.bsc.automation.core.utils.GestureUtils.scrollBy(0.35);
            WaitUtils.pause(Duration.ofMillis(700));
        }
        return s.await(label, Duration.ofSeconds(3));
    }

    /** The dropdown "label | value" (not the table column header with the same label, e.g. "M/B"). */
    private static UiNode filterRow(LabelScreen s, String label) {
        return s.all().stream().filter(n -> LabelScreen.linesOf(n).size() >= 2 && LabelScreen.linesOf(n).get(0).equals(label))
                .findFirst().orElseThrow(() -> new AssertionError("Không thấy bộ lọc " + label));
    }

    /** Value on the same row as {@code label} (right of it), "" when none. */
    private static String rowValue(LabelScreen s, String label) {
        Optional<UiNode> key = s.find(label);
        if (key.isEmpty()) {
            return "";
        }
        UiNode k = key.get();
        return s.all().stream().filter(n -> n != k && Math.abs(n.centerY() - k.centerY()) <= 20 && n.x() > k.x() + k.width())
                .map(LabelScreen::linesOf).filter(l -> !l.isEmpty()).map(l -> l.get(0)).findFirst().orElse("");
    }
}
