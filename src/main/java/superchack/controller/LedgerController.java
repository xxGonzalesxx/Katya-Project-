package superchack.controller;

import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/housing/admin/bills")
public class LedgerController {
    private final JdbcTemplate db;
    private static final int SIZE = 20;
    private static final String FILTER = """
            from housing_bills b join users u using(user_id)
            where strpos(lower(u.email),lower(?)) > 0
            and (? = '' or b.state = ?)
            and (cast(? as date) is null or b.period = ?)
            """;

    public record Row(String email, String period, long kopecks, String state) {}
    public record Ledger(List<Row> rows, long count, long total, long paid, long outstanding, int pageSize) {}

    @GetMapping
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Ledger list(@RequestParam(defaultValue = "") @Size(max=255) String email,
                       @RequestParam(required=false) YearMonth period,
                       @RequestParam(defaultValue = "") @Pattern(regexp="OPEN|PENDING|PAID|CLOSED|") String state,
                       @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page) {
        var date = period == null ? null : period.atDay(1);
        long[] sums = db.queryForObject("""
                select count(*), coalesce(sum(kopecks),0),
                       coalesce(sum(kopecks) filter (where state='PAID'),0)
                """ + FILTER, (rs,i) -> new long[]{rs.getLong(1),rs.getLong(2),rs.getLong(3)},
                email.strip(), state, state, date, date);
        var rows = db.query("select u.email, b.period, b.kopecks, b.state " + FILTER +
                " order by b.period desc, u.email limit ? offset ?",
                (rs,i) -> new Row(rs.getString(1), YearMonth.from(rs.getDate(2).toLocalDate()).toString(),
                        rs.getLong(3),rs.getString(4)), email.strip(), state, state, date, date, SIZE, page * SIZE);
        return new Ledger(rows,sums[0],sums[1],sums[2],sums[1]-sums[2],SIZE);
    }
}
