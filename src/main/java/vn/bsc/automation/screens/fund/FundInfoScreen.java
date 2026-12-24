package vn.bsc.automation.screens.fund;

import org.openqa.selenium.By;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Read-only CCQ pages (16/12/2026):
 * <ul>
 *   <li>Tiện ích > Sao kê chứng chỉ quỹ: "Tất cả mã CCQ", [từ] — [đến], Tổng số lượng tăng / giảm / ròng,
 *       "Không có giao dịch nào"</li>
 *   <li>Tiện ích > Lãi lỗ đã thực hiện: filter + dates, Tổng lãi lỗ, Tổng giá trị vốn, Tổng giá trị bán</li>
 *   <li>Tiện ích > Xác nhận lệnh: filter + dates, "Không có lệnh chờ xác nhận"</li>
 *   <li>Tài sản: Tổng giá trị hiện tại, Tổng giá trị vốn, Lãi/Lỗ "0 ₫ (0.00%)", "Chưa có tài sản"</li>
 * </ul>
 */
public class FundInfoScreen extends FundScreen {

    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Pattern DATE_LINE = Pattern.compile("^\\d{2}/\\d{2}/\\d{4}$");

    private final String anchorLabel;

    public FundInfoScreen(String anchorLabel) {
        this.anchorLabel = anchorLabel;
    }

    @Override
    protected By anchor() {
        return Locators.descStartsWith(anchorLabel);
    }

    /** Page title (top centre, e.g. "Sao kê chứng chỉ quỹ"). */
    public String title() {
        return nodes().stream().filter(n -> n.y() < pt(110) && n.y() > pt(60) && lines(n).size() == 1 && n.x() > pt(60))
                .map(FundScreen::firstLine).findFirst().orElse("");
    }

    public boolean has(String line) {
        String f = Locators.nfc(line);
        return nodes().stream().anyMatch(n -> lines(n).contains(f));
    }

    public Optional<String> value(String label) {
        return columnValue(label);
    }

    /** Signed amount of a value ("+0", "-0", "1,234 ₫ (1.20%)" -> the first number with its sign). */
    public static long signedAmount(String v) {
        String s = v.trim();
        String digits = s.replaceAll("\\(.*\\)", "").replaceAll("[^0-9]", "");
        long n = digits.isEmpty() ? 0 : Long.parseLong(digits);
        return s.startsWith("-") ? -n : n;
    }

    /** The [from] — [to] date filter, empty when the page has none. */
    public Optional<LocalDate[]> dateRange() {
        List<UiNode> dates = nodes().stream().filter(n -> DATE_LINE.matcher(firstLine(n)).matches() && n.y() < pt(230))
                .sorted(java.util.Comparator.comparingInt(UiNode::x)).toList();
        if (dates.size() < 2) {
            return Optional.empty();
        }
        return Optional.of(new LocalDate[]{LocalDate.parse(firstLine(dates.get(0)), DATE),
            LocalDate.parse(firstLine(dates.get(1)), DATE)});
    }

    /** Placeholder of the fund filter ("Tất cả mã CCQ"). */
    public Optional<String> fundFilter() {
        return nodes().stream().filter(n -> n.className().endsWith("EditText") && n.y() < pt(170))
                .map(n -> Locators.nfc(n.text() == null || n.text().isBlank() ? n.desc() : n.text()).trim()).findFirst();
    }
}
