package vn.bsc.automation.unit;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;
import vn.bsc.automation.data.FundOrderCase;
import vn.bsc.automation.data.FundOrderCase.Side;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** CCQ order data: default file, every periodic cycle, referral fallback, validation, imported files. */
public class FundOrderDataTest {

    private static final String HEADER = "id,enabled,side,mode,fund,toFund,payment,amount,quantity,cycle,repeatOn,repeatDay,"
            + "subAccount,referral,description\n";

    @AfterMethod(alwaysRun = true)
    public void reset() {
        System.clearProperty("fund.referral.code");
    }

    @Test(groups = "unit")
    public void defaultDataCoversEveryCycleAndSide() {
        List<FundOrderCase> all = FundOrderCase.load("testdata/fund_orders.csv");
        assertThat(all.stream().filter(FundOrderCase::periodic).map(FundOrderCase::cycle))
                .containsExactlyInAnyOrderElementsOf(FundOrderCase.CYCLES);
        assertThat(all.stream().map(FundOrderCase::side)).contains(Side.BUY, Side.SELL, Side.SWITCH);
        assertThat(all.stream().filter(c -> c.side() == Side.BUY && !c.periodic()).map(FundOrderCase::payment))
                .contains(FundOrderCase.Payment.TKCK, FundOrderCase.Payment.MANUAL);
        FundOrderCase q = all.stream().filter(c -> FundOrderCase.QUARTERLY.equals(c.cycle())).findFirst().orElseThrow();
        assertThat(q.repeatOn()).startsWith("Tháng thứ");
        assertThat(q.repeatDay()).matches("Ngày \\d+");
    }

    @Test(groups = "unit")
    public void referralFallsBackToConfigUnlessNone() throws IOException {
        Path f = write(HEADER
                + "A,true,BUY,NORMAL,DFVN-FIX,,TKCK,MIN,,,,,,,\n"
                + "B,true,BUY,NORMAL,DFVN-FIX,,TKCK,MIN,,,,,,REF123,\n"
                + "C,true,BUY,NORMAL,DFVN-FIX,,TKCK,MIN,,,,,,NONE,\n"
                + "D,true,SELL,NORMAL,DFVN-FIX,,,,MIN,,,,,REF123,\n");
        List<FundOrderCase> rows = FundOrderCase.load(f.toString()); // imported file on disk
        assertThat(rows.get(0).effectiveReferral()).isEmpty();
        System.setProperty("fund.referral.code", "BSC001");
        assertThat(rows.get(0).effectiveReferral()).isEqualTo("BSC001");
        assertThat(rows.get(1).effectiveReferral()).isEqualTo("REF123");
        assertThat(rows.get(2).effectiveReferral()).as("NONE").isEmpty();
        assertThat(rows.get(3).effectiveReferral()).as("Bán không có ô giới thiệu").isEmpty();
    }

    @Test(groups = "unit")
    public void invalidRowsAreRejected() throws IOException {
        assertThatThrownBy(() -> FundOrderCase.load(write(HEADER + "P,true,BUY,PERIODIC,DFVN-FIX,,MANUAL,MIN,,Hàng tuần,,,,,\n").toString()))
                .hasMessageContaining("TKCK");
        assertThatThrownBy(() -> FundOrderCase.load(write(HEADER + "P,true,BUY,PERIODIC,DFVN-FIX,,TKCK,MIN,,Hàng ngày,,,,,\n").toString()))
                .hasMessageContaining("cycle");
        assertThatThrownBy(() -> FundOrderCase.load(write(HEADER + "S,true,SWITCH,NORMAL,DFVN-FIX,,,,MIN,,,,,,\n").toString()))
                .hasMessageContaining("toFund");
        assertThatThrownBy(() -> FundOrderCase.load(write(HEADER + "S,true,SELL,NORMAL,DFVN-FIX,,,,,,,,,,\n").toString()))
                .hasMessageContaining("quantity");
    }

    private static Path write(String csv) throws IOException {
        Path f = Files.createTempFile("fund_orders", ".csv");
        Files.writeString(f, csv, StandardCharsets.UTF_8);
        f.toFile().deleteOnExit();
        return f;
    }
}
