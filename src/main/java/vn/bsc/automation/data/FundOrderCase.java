package vn.bsc.automation.data;

import vn.bsc.automation.core.config.ConfigReader;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * One row of the CCQ order data ({@code testdata/fund_orders.csv}, or an imported file {@code -Dfund.orders.file=...}).
 * Columns: id, enabled, side, mode, fund, toFund, payment, amount, quantity, cycle, repeatOn, repeatDay, subAccount,
 * referral, description (see the header comment of the CSV).
 */
public record FundOrderCase(String id, boolean enabled, Side side, Mode mode, String fund, String toFund,
                            Payment payment, Long amount, String quantity, String cycle, String repeatOn,
                            String repeatDay, String subAccount, String referral, String description) {

    /** Order tab of the CCQ form. */
    public enum Side {
        BUY("Mua"), SELL("Bán"), SWITCH("Chuyển đổi");

        public final String label;

        Side(String label) {
            this.label = label;
        }
    }

    public enum Mode { NORMAL, PERIODIC }

    /** Payment method of a buy, with the label shown in the app. */
    public enum Payment {
        TKCK("Tài khoản chứng khoán"),
        MANUAL("Chuyển khoản thủ công");

        public final String label;

        Payment(String label) {
            this.label = label;
        }
    }

    /** Cycles of "Chương trình định kỳ" (app labels, 16/12/2026). */
    public static final List<String> CYCLES = List.of("Hàng tuần", "2 tuần 1 lần", "Hàng tháng", "Hàng quý");
    public static final String QUARTERLY = "Hàng quý";
    /** Referral column value that forces an empty "Mã người giới thiệu" even when fund.referral.code is set. */
    public static final String NO_REFERRAL = "NONE";

    /** True when the amount is "MIN": use the fund's minimum shown on the form. */
    public boolean usesMinimum() {
        return amount == null;
    }

    public boolean periodic() {
        return mode == Mode.PERIODIC;
    }

    /**
     * Referral code to type: the row value, else {@code fund.referral.code} (config / .env FUND_REFERRAL_CODE);
     * "" = leave the field empty (also for "NONE"). Sell orders have no referral field.
     */
    public String effectiveReferral() {
        if (side == Side.SELL || NO_REFERRAL.equalsIgnoreCase(referral)) {
            return "";
        }
        if (referral != null) {
            return referral;
        }
        return ConfigReader.get("fund.referral.code", "");
    }

    public static List<FundOrderCase> load(String resource) {
        return CsvReader.read(resource).stream().map(FundOrderCase::from).collect(Collectors.toList());
    }

    static FundOrderCase from(Map<String, String> r) {
        String id = r.get("id").trim();
        String amount = val(r, "amount");
        Side side = Side.valueOf(def(val(r, "side"), "BUY").toUpperCase(Locale.ROOT));
        Mode mode = Mode.valueOf(def(val(r, "mode"), "NORMAL").toUpperCase(Locale.ROOT));
        Payment payment = Payment.valueOf(def(val(r, "payment"), "TKCK").toUpperCase(Locale.ROOT));
        String cycle = val(r, "cycle");
        if (mode == Mode.PERIODIC) {
            require(side == Side.BUY, id, "Chương trình định kỳ chỉ có ở lệnh Mua");
            require(payment == Payment.TKCK, id, "Chương trình định kỳ chỉ thanh toán bằng TKCK");
            require(cycle != null && CYCLES.contains(cycle), id, "cycle phải là một trong " + CYCLES);
            require(!QUARTERLY.equals(cycle) || val(r, "repeatOn") == null || val(r, "repeatOn").startsWith("Tháng thứ"),
                    id, "Hàng quý: repeatOn = \"Tháng thứ 1..3\", repeatDay = \"Ngày N\"");
        }
        if (side == Side.SWITCH) {
            require(val(r, "toFund") != null, id, "Chuyển đổi cần toFund (mã mua chuyển đổi)");
        }
        if (side != Side.BUY) {
            require(val(r, "quantity") != null, id, side.label + " cần quantity (số CCQ, MIN hoặc ALL)");
        }
        return new FundOrderCase(id, Boolean.parseBoolean(def(val(r, "enabled"), "true")), side, mode,
                resolveFund(r.get("fund").trim()), resolveFund(val(r, "toFund")), payment,
                amount == null || "MIN".equalsIgnoreCase(amount) ? null : Long.parseLong(amount.replace(",", "")),
                val(r, "quantity"), cycle, val(r, "repeatOn"), val(r, "repeatDay"), val(r, "subAccount"),
                val(r, "referral"), def(val(r, "description"), ""));
    }

    /**
     * "$fund.code" -> the fund of the environment (config fund.code: prod DFVN-FIX, UAT VCBFMGF...): the fund lists of
     * production and UAT differ (18/12/2026: DFVN-FIX does not exist on UAT). A plain code is used as it is.
     */
    static String resolveFund(String v) {
        if (v == null || !v.startsWith("$")) {
            return v;
        }
        return ConfigReader.getRequired(v.substring(1));
    }

    private static String val(Map<String, String> r, String k) {
        String s = r.get(k);
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String def(String s, String d) {
        return s == null ? d : s;
    }

    private static void require(boolean ok, String id, String msg) {
        if (!ok) {
            throw new IllegalArgumentException(id + ": " + msg);
        }
    }

    @Override
    public String toString() {
        String what = switch (side) {
            case BUY -> mode == Mode.PERIODIC ? "MUA ĐỊNH KỲ " + cycle : "MUA " + payment;
            case SELL -> "BÁN " + quantity;
            case SWITCH -> "CHUYỂN ĐỔI → " + toFund + " " + quantity;
        };
        return id + " [" + fund + " " + what + "]";
    }
}
