package superchack.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import superchack.service.MailService;
import superchack.service.SberSandbox;

import java.security.Principal;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/housing")
@RequiredArgsConstructor
public class HousingController {
    private final JdbcTemplate db;
    private final SberSandbox sber;
    private final MailService mail;

    public record Invite(@Email @NotBlank String email) {}
    public record Charge(@Email @NotBlank String email, @NotNull YearMonth period,
                         @NotNull @Min(1) @Max(999999999999L) Long kopecks) {}
    public record Bill(UUID id, String period, long kopecks, String state, boolean canCheckout) {}
    public record Account(String residency, List<Bill> bills) {}
    public record Checkout(String url) {}

    @PostMapping("/admin/invitations")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void invite(@Valid @RequestBody Invite invite) {
        String email = invite.email().strip().toLowerCase(Locale.ROOT);
        int count = db.update("""
                insert into residency(user_id) select user_id from users
                where email=? and email_verified and is_active and role='STUDENT'
                on conflict(user_id) do nothing
                """, email);
        if (count == 1) {
            mail.sendInvite(email);
        } else if (!Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from residency join users using(user_id) where email=?)
                """, Boolean.class, email))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @PostMapping("/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(Principal user) {
        if (db.update("update residency set accepted=true where user_id=(select user_id from users where email=?)",
                user.getName()) == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @PostMapping("/admin/bills")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void charge(@Valid @RequestBody Charge charge) {
        int count = db.update("""
                insert into housing_bills(id,user_id,period,kopecks)
                select ?,u.user_id,?,? from users u join residency r using(user_id)
                where u.email=? and r.accepted on conflict(user_id,period) do nothing
                """, UUID.randomUUID(), charge.period().atDay(1), charge.kopecks(),
                charge.email().strip().toLowerCase(Locale.ROOT));
        if (count == 0) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @GetMapping
    public Account account(Principal user) {
        var membership = db.queryForList("""
                select accepted from residency join users using(user_id) where email=?
                """, Boolean.class, user.getName());
        if (membership.isEmpty() || !membership.getFirst())
            return new Account(membership.isEmpty() ? "NONE" : "INVITED", List.of());
        var bills = db.query("""
                select b.id,b.period,b.kopecks,b.state,b.form_url from housing_bills b join users using(user_id)
                where email=? order by period desc
                """, (rs, i) -> new Bill(rs.getObject("id", UUID.class),
                YearMonth.from(rs.getDate("period").toLocalDate()).toString(), rs.getLong("kopecks"),
                rs.getString("state"),
                "OPEN".equals(rs.getString("state")) || ("PENDING".equals(rs.getString("state")) && rs.getString("form_url") != null)), user.getName());
        return new Account("ACCEPTED", bills);
    }

    private record Payment(long kopecks, UUID bankId, String url, String state) {}

    private Payment paymentFor(UUID id, Principal user) {
        return db.query("""
                select b.* from housing_bills b join users using(user_id)
                where b.id=? and email=?
                """, (rs,i) -> new Payment(rs.getLong("kopecks"),rs.getObject("bank_id", UUID.class),
                rs.getString("form_url"), rs.getString("state")), id,user.getName()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping("/{id}/checkout")
    public Checkout checkout(@PathVariable UUID id, Principal user) {
        Payment payment = paymentFor(id,user);
        if (List.of("PAID","CLOSED").contains(payment.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (payment.url() != null) return new Checkout(payment.url());
        sber.requireConfigured();
        // Commit the attempt before calling the gateway. A lost response must not trigger a second order.
        if (db.update("update housing_bills set state='PENDING' where id=? and state='OPEN'", id) != 1)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        var order = sber.register(id,payment.kopecks());
        db.update("update housing_bills set bank_id=?, form_url=? where id=?",
                order.id(),order.url(),id);
        return new Checkout(order.url());
    }

    @PostMapping("/{id}/refresh")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void refresh(@PathVariable UUID id, Principal user) {
        Payment payment = paymentFor(id,user);
        if (!"PENDING".equals(payment.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        String state = sber.status(id,payment.kopecks(),payment.bankId());
        db.update("update housing_bills set state=? where id=? and state='PENDING'",state,id);
    }
}
