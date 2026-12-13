package superchack.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@RestController
@RequestMapping("/api/registration")
public class RegistrationController {
    private final JdbcTemplate db;
    private final TransactionTemplate transactions;
    private final ObjectProvider<JavaMailSender> smtp;
    private final PasswordEncoder passwords;
    private final String origin;
    private final String from;
    private final SecureRandom random = new SecureRandom();

    public RegistrationController(TransactionTemplate transactions, JdbcTemplate db, ObjectProvider<JavaMailSender> smtp, PasswordEncoder passwords,
            @Value("${dormhub.public-url:http://localhost:8080}") String origin,
            @Value("${dormhub.mail-from:${spring.mail.username:}}") String from) {
        this.db = db;
        this.transactions = transactions;
        this.smtp = smtp;
        this.passwords = passwords;
        this.origin = origin;
        this.from = from;
    }

    public record Address(@NotBlank @Email @Size(max=255) String email) {}
    public record Confirmation(@NotBlank @Pattern(regexp="[a-zA-Z0-9_-]{43}") String token,
                               @NotBlank @Size(min=8, max=72) String password) {}

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void request(@Valid @RequestBody Address input) {
        var sender = smtp.getIfAvailable();
        if (sender == null || from.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        String email = input.email().strip().toLowerCase(Locale.ROOT);
        String token = transactions.execute(tx -> reserve(email));
        if (token == null) return;
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Регистрация в DormHub");
        message.setText("Чтобы зарегистрироваться, откройте ссылку и задайте пароль. Ссылка действует 30 минут.\n"
                + origin + "/#/confirm?token=" + token);
        try {
            sender.send(message);
        } catch (MailException error) {
            db.update("delete from registration_links where email=? and digest=?", email, digest(token));
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    private String reserve(String email) {
        // Serialize issuance so concurrent requests also respect the demo sender's quota.
        db.execute("select pg_advisory_xact_lock(17458321)");
        db.update("delete from registration_links where issued_at < now() - interval '24 hours'");
        if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from users where lower(email)=?)", Boolean.class, email))) return null;
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        int issued = db.update("""
                insert into registration_links(email,digest) values (?,?)
                on conflict(email) do update set digest=excluded.digest, issued_at=now()
                where registration_links.issued_at < now() - interval '5 minutes'
                """, email, digest(token));
        if (issued == 0) return null;
        db.update("delete from registration_mail_quota where day < current_date");
        if (db.update("""
                insert into registration_mail_quota values(current_date,1)
                on conflict(day) do update set sent=registration_mail_quota.sent+1
                where registration_mail_quota.sent < 100
                """) == 0) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        return token;
    }

    @PostMapping("/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void confirm(@Valid @RequestBody Confirmation input) {
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var emails = db.queryForList("""
                delete from registration_links where digest=? and issued_at > now() - interval '30 minutes'
                returning email
                """, String.class, digest(input.token()));
        if (emails.isEmpty()) throw new ResponseStatusException(HttpStatus.GONE);
        int inserted = db.update("""
                insert into users(email,password,role,is_active,create_at,email_verified)
                values (?,?,'STUDENT',true,now(),true) on conflict(email) do nothing
                """, emails.getFirst(), passwords.encode(input.password()));
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    private String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
