package vn.bsc.automation.screens.fund;

import io.qameta.allure.Allure;
import org.openqa.selenium.By;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Screen after "Xác nhận lệnh mua" (16/12/2026):
 * <ul>
 *   <li>TKCK: "Đặt lệnh mua thành công" / "Lệnh mua Chứng chỉ quỹ của Quý khách đã được tiếp nhận và đang chờ xử lý."
 *       + timeline Đặt lệnh / Thanh toán / Hoàn tất, Mã quỹ, Số tiền, Phương thức, Số hiệu lệnh (REQ...), Trạng thái
 *       "Đang xử lý", "Xem sổ lệnh".</li>
 *   <li>Chuyển khoản thủ công: "Đặt lệnh mua thành công" / "Quý khách vui lòng chuyển tiền đặt mua CCQ trước 12:00
 *       21/12/2026" + Số tiền thanh toán, Tên tài khoản, Số tài khoản, Ngân hàng, Nội dung, QR code, "Tải QR code".</li>
 * </ul>
 * Note: "Số hiệu lệnh" here (REQ2026...) is a request id - the order book shows another number (2026121600030x).
 */
public class FundOrderResult extends FundScreen {

    private static final Pattern SUCCESS = Pattern.compile("(?i).*thành công.*");
    private static final Pattern ERROR = Pattern.compile("(?i).*(không thành công|thất bại|lỗi|không đủ|vượt|tối thiểu|"
            + "không hợp lệ|ngoài giờ|E_[A-Z_]+).*");
    /** Form hint "Tối thiểu 100,000 VND" may stay in the tree under the result: never an outcome. */
    private static final Pattern FORM_HINT = Pattern.compile("^Tối thiểu .*");

    private String title = "";
    private String message = "";

    @Override
    protected By anchor() {
        return Locators.descContains("thành công");
    }

    /** Waits for the success title or an error message (dialog / toast); records what the app said. */
    public FundOrderResult waitForOutcome() {
        String[] found = {null};
        WaitUtils.condition(() -> {
            for (UiNode n : nodes()) {
                String first = firstLine(n);
                if (lines(n).size() == 1 && !FORM_HINT.matcher(first).matches()
                        && (SUCCESS.matcher(first).matches() || ERROR.matcher(first).matches())) {
                    found[0] = first;
                    return true;
                }
            }
            return false;
        }, LOAD);
        title = found[0] == null ? "" : found[0];
        message = nodes().stream().map(FundScreen::firstLine)
                .filter(l -> l.startsWith("Lệnh mua") || l.startsWith("Quý khách") || ERROR.matcher(l).matches())
                .filter(l -> !l.equals(title)).findFirst().orElse("");
        evidence("Kết quả đặt lệnh CCQ");
        Allure.addAttachment("Thông báo", title + (message.isEmpty() ? "" : "\n" + message));
        return this;
    }

    public boolean success() {
        return SUCCESS.matcher(title).matches() && !title.toLowerCase().contains("không thành công");
    }

    public String title() {
        return title;
    }

    public String message() {
        return message;
    }

    public Optional<String> value(String label) {
        return columnValue(label);
    }

    public Optional<String> requestId() {
        return value("Số hiệu lệnh");
    }

    public Optional<String> status() {
        return value("Trạng thái");
    }

    /** Manual transfer: bank details shown to the customer. */
    public List<String> missingTransferInfo() {
        return List.of("Số tiền thanh toán", "Tên tài khoản", "Số tài khoản", "Ngân hàng", "Nội dung").stream()
                .filter(l -> value(l).map(String::isBlank).orElse(true)).toList();
    }

    public boolean hasQrCode() {
        return node(n -> firstLine(n).equalsIgnoreCase("qr code")).isPresent();
    }

    /** "Xem sổ lệnh" -> CCQ order book (normal orders). */
    public FundOrderBookScreen openOrderBook(boolean periodic) {
        tapNode(waitFirstLine("Xem sổ lệnh", LOAD));
        return new FundOrderBookScreen(periodic).waitUntilLoaded();
    }
}
