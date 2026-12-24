package vn.bsc.automation.screens.fund;

import io.qameta.allure.Allure;
import io.qameta.allure.Step;
import org.openqa.selenium.By;
import vn.bsc.automation.core.driver.DeviceActions;
import vn.bsc.automation.core.utils.Locators;
import vn.bsc.automation.core.utils.UiNode;
import vn.bsc.automation.core.utils.WaitUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CCQ "Sổ lệnh" (16/12/2026).
 * <ul>
 *   <li>Lệnh thường: "Lệnh đang mở (n)" + "Lịch sử"; row "DFVN-FIX | Mua | 100,000 ₫ | Ngày giao dịch: 22/12/2026 |
 *       Đang xử lý". Tapping a row expands its details (Ngày đặt lệnh, Số hiệu lệnh, Phương thức thanh toán...) and
 *       the buttons "Hủy lệnh" (+ "Xem QR Code" for a manual transfer). Cancel: "XÁC NHẬN HỦY LỆNH" (Số hiệu lệnh,
 *       Giá trị, Thời gian đặt) -> "Xác nhận hủy lệnh" -> toast "Hủy lệnh DFVN-FIX thành công." -> "Lịch sử lệnh".</li>
 *   <li>Chương trình định kỳ: "Chương trình định kỳ (n)" + filter "Đã hủy"; empty state "Thiết lập chương trình định
 *       kỳ". Rows / cancel of a periodic program NOT surveyed yet (no program was registered).</li>
 * </ul>
 */
public class FundOrderBookScreen extends FundScreen {

    /** One order row. {@code details} is filled only after {@link #expand}. */
    public record Row(String fund, String side, long amount, String tradeDate, String status, UiNode node) {
    }

    private static final Pattern OPEN_COUNT = Pattern.compile("^(Lệnh đang mở|Chương trình định kỳ) \\((\\d+)\\)$");
    private static final String[] DETAIL_KEYS = {"Ngày đặt lệnh", "Số lượng dự kiến", "Số hiệu lệnh", "Kênh đặt lệnh",
        "SL khớp", "Giá khớp", "Phí giao dịch", "Người giới thiệu", "Phương thức thanh toán"};

    private final boolean periodic;

    public FundOrderBookScreen(boolean periodic) {
        this.periodic = periodic;
    }

    @Override
    protected By anchor() {
        return Locators.descStartsWith(periodic ? "Chương trình định kỳ (" : "Lệnh đang mở (");
    }

    /** n of "Lệnh đang mở (n)" / "Chương trình định kỳ (n)". */
    public int openCount() {
        return nodes().stream().map(FundScreen::firstLine).map(OPEN_COUNT::matcher).filter(Matcher::matches)
                .findFirst().map(m -> Integer.parseInt(m.group(2)))
                .orElseThrow(() -> new AssertionError("Không đọc được số lệnh đang mở"));
    }

    /** Order rows on screen (open orders, or history after {@link #openHistory()}). */
    public List<Row> rows() {
        List<Row> out = new ArrayList<>();
        for (UiNode n : nodes()) {
            List<String> l = lines(n);
            int date = indexStartingWith(l, "Ngày giao dịch:");
            if (date < 3 || date + 1 >= l.size() || !java.util.Set.of("Mua", "Bán", "Chuyển đổi").contains(l.get(1))) {
                continue;
            }
            out.add(new Row(l.get(0), l.get(1), amountOf(l.get(2)), l.get(date).substring("Ngày giao dịch:".length()).trim(),
                    l.get(date + 1), n));
        }
        return out;
    }

    /** Taps a row (unless already expanded) and returns its details (Số hiệu lệnh, Ngày đặt lệnh, Phương thức...). */
    public Map<String, String> expand(Row row) {
        if (detailsAt(row).isEmpty()) {
            tapNode(row.node());
        }
        Map<String, String> d = new LinkedHashMap<>();
        WaitUtils.condition(() -> {
            d.clear();
            detailsAt(row).ifPresent(d::putAll);
            return d.containsKey("Số hiệu lệnh");
        }, Duration.ofSeconds(8));
        return d;
    }

    /** Details block of an expanded row: the container starting at the row's top that lists "Số hiệu lệnh". */
    private Optional<Map<String, String>> detailsAt(Row row) {
        return nodes().stream().filter(n -> lines(n).contains("Số hiệu lệnh") && Math.abs(n.y() - row.node().y()) <= pt(4))
                .findFirst().map(n -> {
                    List<String> l = lines(n);
                    Map<String, String> d = new LinkedHashMap<>();
                    for (String k : DETAIL_KEYS) {
                        int i = l.indexOf(k);
                        if (i >= 0 && i + 1 < l.size()) {
                            d.put(k, l.get(i + 1));
                        }
                    }
                    return d;
                });
    }

    /** i-th row, re-read from the screen (expanding a row moves the rows below it). */
    private Optional<Row> rowAt(int i) {
        List<Row> rs = rows();
        return i < rs.size() ? Optional.of(rs.get(i)) : Optional.empty();
    }

    /**
     * Open order of this run: same fund / amount / payment, status "Đang xử lý", placed at or after {@code placedFrom}
     * ("dd/MM/yyyy HH:mm:ss"). Returns its details (Số hiệu lệnh = the key used to cancel it).
     */
    public Optional<Map<String, String>> findOpen(String fund, long amount, String payment, java.time.LocalDateTime placedFrom) {
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        for (int i = 0; rowAt(i).isPresent(); i++) {
            Row r = rowAt(i).get();
            if (!r.fund().equals(fund) || r.amount() != amount) {
                continue;
            }
            Map<String, String> d = expand(r);
            String placed = d.getOrDefault("Ngày đặt lệnh", "");
            boolean recent = !placed.isEmpty() && !java.time.LocalDateTime.parse(placed, f).isBefore(placedFrom.withNano(0));
            if (recent && payment.equals(d.get("Phương thức thanh toán"))) {
                d.put("Trạng thái", r.status());
                Allure.addAttachment("Lệnh trong Sổ lệnh CCQ", d.toString());
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    /**
     * Newest open order of {@code fund} (side "Mua" / "Bán" / null = any) placed at or after {@code placedFrom}:
     * for orders whose row amount is not known in advance (Bán / Chuyển đổi by quantity).
     */
    public Optional<Map<String, String>> findNewest(String fund, String side, java.time.LocalDateTime placedFrom) {
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
        Map<String, String> best = null;
        java.time.LocalDateTime bestAt = null;
        for (int i = 0; rowAt(i).isPresent(); i++) {
            Row r = rowAt(i).get();
            if (!r.fund().equals(fund) || side != null && !side.equals(r.side())) {
                continue;
            }
            Map<String, String> d = expand(r);
            String placed = d.getOrDefault("Ngày đặt lệnh", "");
            if (placed.isEmpty()) {
                continue;
            }
            java.time.LocalDateTime at = java.time.LocalDateTime.parse(placed, f);
            if (!at.isBefore(placedFrom.withNano(0)) && (bestAt == null || at.isAfter(bestAt))) {
                d.put("Trạng thái", r.status());
                best = d;
                bestAt = at;
            }
        }
        if (best != null) {
            Allure.addAttachment("Lệnh trong Sổ lệnh CCQ", best.toString());
        }
        return Optional.ofNullable(best);
    }

    /**
     * Cancels the open order {@code orderNo} ONLY: the confirmation sheet must show that number, otherwise the sheet
     * is closed and nothing is cancelled. Returns the toast ("Hủy lệnh DFVN-FIX thành công.") or "" if not caught.
     */
    @Step("Huỷ lệnh CCQ {orderNo}")
    public String cancel(String orderNo) {
        Row target = null;
        for (int i = 0; target == null && rowAt(i).isPresent(); i++) {
            Row r = rowAt(i).get();
            if (orderNo.equals(expand(r).get("Số hiệu lệnh"))) {
                target = rowAt(i).get(); // re-read: position after the expansion
            }
        }
        if (target == null) {
            evidence("Không thấy lệnh " + orderNo);
            throw new AssertionError("Lệnh đang mở không có Số hiệu lệnh " + orderNo);
        }
        int top = target.node().y();
        // the "Hủy lệnh" button of THIS row: the first one below the row top (other rows may be expanded too)
        tapNode(waitNode(n -> firstLine(n).equals("Hủy lệnh") && lines(n).size() == 1 && n.y() > top
                && nodes().stream().noneMatch(o -> firstLine(o).equals("Hủy lệnh") && o.y() > top && o.y() < n.y()),
                Duration.ofSeconds(8), "nút Hủy lệnh"));
        FundConfirmDialog sheet = new FundConfirmDialog().waitUntilLoaded();
        String shown = sheet.value("Số hiệu lệnh").orElse("");
        if (!orderNo.equals(shown)) {
            sheet.dismiss();
            throw new AssertionError("Màn xác nhận huỷ hiện lệnh " + shown + " thay vì " + orderNo + " - KHÔNG huỷ");
        }
        evidence("Xác nhận huỷ lệnh CCQ " + orderNo);
        tapNode(waitNode(n -> firstLine(n).equals("Xác nhận hủy lệnh"), LOAD, "nút Xác nhận hủy lệnh"));
        String[] toast = {""};
        WaitUtils.condition(() -> {
            nodes().stream().map(FundScreen::firstLine).filter(l -> l.startsWith("Hủy lệnh") && l.length() > "Hủy lệnh".length() + 2)
                    .findFirst().ifPresent(t -> toast[0] = t);
            return !toast[0].isEmpty() || nodeByFirstLine("Lịch sử lệnh").isPresent();
        }, LOAD);
        Allure.addAttachment("Thông báo huỷ", toast[0]);
        return toast[0];
    }

    /** Chương trình định kỳ, empty state: "Thiết lập chương trình định kỳ" -> buy form with "Chọn mã Chứng chỉ quỹ". */
    public void openSetup() {
        tapNode(waitFirstLine("Thiết lập chương trình định kỳ", LOAD));
    }

    /** "Lịch sử" -> "Lịch sử lệnh" (last 3 months). The app also lands here by itself after a cancel. */
    public FundOrderBookScreen openHistory() {
        // after a cancel the app opens "Lịch sử lệnh" by itself (with a transition): wait for the page OR the link
        UiNode where = waitNode(n -> firstLine(n).equals("Lịch sử lệnh") || firstLine(n).equals("Lịch sử"), LOAD,
                "Lịch sử lệnh / Lịch sử");
        if (firstLine(where).equals("Lịch sử")) {
            tapNode(where);
        }
        waitNode(n -> firstLine(n).startsWith("Kết quả tra cứu"), LOAD, "Kết quả tra cứu");
        return this;
    }

    /** Status of {@code orderNo} in the history (expands the rows one by one from the top). */
    public Optional<String> historyStatus(String orderNo) {
        openHistory();
        for (int i = 0; rowAt(i).isPresent(); i++) {
            Row r = rowAt(i).get();
            if (r.node().y() > DeviceActions.windowSize().getHeight() * 0.9) {
                break;
            }
            if (orderNo.equals(expand(r).get("Số hiệu lệnh"))) {
                return Optional.of(r.status());
            }
        }
        return Optional.empty();
    }

    /** History "&lt;" back to the open orders. */
    public FundOrderBookScreen backToOpenOrders() {
        if (nodeByFirstLine("Lịch sử lệnh").isPresent()) {
            DeviceActions.back();
        }
        return waitUntilLoaded();
    }

    private static int indexStartingWith(List<String> l, String prefix) {
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).startsWith(prefix)) {
                return i;
            }
        }
        return -1;
    }
}
