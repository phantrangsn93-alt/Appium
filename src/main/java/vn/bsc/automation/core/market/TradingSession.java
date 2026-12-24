package vn.bsc.automation.core.market;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides whether "now" is inside a trading session of an exchange, from {@code config/sessions.properties}.
 * Session names: ATO, CONTINUOUS, ATC, PLO, TRADING (= ATO | CONTINUOUS | ATC), ANY (always open).
 */
public final class TradingSession {

    public static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Properties P = new Properties();
    private static final Set<LocalDate> HOLIDAYS;

    static {
        try (InputStream in = TradingSession.class.getClassLoader().getResourceAsStream("config/sessions.properties")) {
            if (in == null) {
                throw new IllegalStateException("config/sessions.properties not found");
            }
            P.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        HOLIDAYS = Arrays.stream(P.getProperty("holidays", "").split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).map(LocalDate::parse).collect(Collectors.toSet());
    }

    private TradingSession() {
    }

    public static boolean isTradingDay(LocalDate d) {
        return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && !HOLIDAYS.contains(d);
    }

    /**
     * Forced phase ({@code trading.phase} = PRE_OPEN | ATO | CONTINUOUS | BREAK | ATC | PLO | CLOSED; empty/AUTO =
     * from the clock). For test environments whose trading engine does not follow the real time - UAT 18/12/2026 runs
     * on a simulated date and holds every order as "Chờ gửi" (out of session) during the real session.
     */
    public static java.util.Optional<Phase> forcedPhase() {
        String v = vn.bsc.automation.core.config.ConfigReader.get("trading.phase", "");
        if (v == null || v.isBlank() || "AUTO".equalsIgnoreCase(v.trim())) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(Phase.valueOf(v.trim().toUpperCase(java.util.Locale.ROOT)));
    }

    /** True when {@code now} is inside ANY of the given sessions of the exchange. */
    public static boolean isOpen(String exchange, List<String> sessions, ZonedDateTime now) {
        if (sessions.contains("ANY")) {
            return true;
        }
        ZonedDateTime t = now.withZoneSameInstant(VN);
        if (!isTradingDay(t.toLocalDate())) {
            return false;
        }
        for (String s : sessions) {
            List<String> names = "TRADING".equals(s) ? List.of("ATO", "CONTINUOUS", "ATC") : List.of(s);
            for (String n : names) {
                if (inRanges(P.getProperty(exchange + "." + n, ""), t.toLocalTime())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@link #isOpen} at the current time, or for the forced phase {@code trading.phase} when set. */
    public static boolean isOpenNow(String exchange, List<String> sessions) {
        java.util.Optional<Phase> forced = forcedPhase();
        if (forced.isPresent() && !sessions.contains("ANY")) {
            String f = forced.get().name();
            return sessions.stream().anyMatch(s -> s.equals(f)
                    || "TRADING".equals(s) && List.of("ATO", "CONTINUOUS", "ATC").contains(f));
        }
        return isOpen(exchange, sessions, ZonedDateTime.now(VN));
    }

    /** {@link #phase} at the current time, or the forced phase {@code trading.phase} when set. */
    public static Phase phaseNow(String exchange) {
        return forcedPhase().orElseGet(() -> phase(exchange, ZonedDateTime.now(VN)));
    }

    /** Phase of the trading day for an exchange (sessions.properties). */
    public enum Phase { PRE_OPEN, ATO, CONTINUOUS, BREAK, ATC, PLO, CLOSED }

    /**
     * Phase at {@code now}: inside a session (ATO / CONTINUOUS / ATC / PLO), before the first session of a trading
     * day (PRE_OPEN), between two sessions (BREAK, e.g. lunch) or after the last one / on a non-trading day (CLOSED).
     */
    public static Phase phase(String exchange, ZonedDateTime now) {
        ZonedDateTime t = now.withZoneSameInstant(VN);
        if (!isTradingDay(t.toLocalDate())) {
            return Phase.CLOSED;
        }
        LocalTime time = t.toLocalTime();
        LocalTime first = null;
        LocalTime last = null;
        for (Phase p : List.of(Phase.ATO, Phase.CONTINUOUS, Phase.ATC, Phase.PLO)) {
            String ranges = P.getProperty(exchange + "." + p.name(), "");
            if (inRanges(ranges, time)) {
                return p;
            }
            for (String r : ranges.split(",")) {
                String[] x = r.trim().split("-");
                if (x.length == 2) {
                    LocalTime from = LocalTime.parse(x[0].trim());
                    LocalTime to = LocalTime.parse(x[1].trim());
                    first = first == null || from.isBefore(first) ? from : first;
                    last = last == null || to.isAfter(last) ? to : last;
                }
            }
        }
        if (first != null && time.isBefore(first)) {
            return Phase.PRE_OPEN;
        }
        return last != null && time.isBefore(last) ? Phase.BREAK : Phase.CLOSED;
    }

    static boolean inRanges(String ranges, LocalTime time) {
        for (String r : ranges.split(",")) {
            String[] p = r.trim().split("-");
            if (p.length == 2 && !time.isBefore(LocalTime.parse(p[0].trim())) && time.isBefore(LocalTime.parse(p[1].trim()))) {
                return true;
            }
        }
        return false;
    }
}
