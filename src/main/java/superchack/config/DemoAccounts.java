package superchack.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import superchack.entity.Role;
import superchack.entity.Users;
import superchack.repository.UserRepository;
import java.time.LocalDateTime;

@Component
@Profile("demo")
public class DemoAccounts implements CommandLineRunner {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String adminPassword;
    private final String studentPassword;

    public DemoAccounts(UserRepository users, PasswordEncoder encoder,
                        @Value("${demo.admin.password}") String adminPassword,
                        @Value("${demo.student.password}") String studentPassword) {
        this.users = users;
        this.encoder = encoder;
        this.adminPassword = adminPassword;
        this.studentPassword = studentPassword;
    }

    @Override
    @Transactional
    public void run(String... args) {
        create("admin@dormhub.test", adminPassword, Role.ADMIN);
        create("student@dormhub.test", studentPassword, Role.STUDENT);
    }

    private void create(String email, String password, Role role) {
        if (users.findByEmail(email).isPresent()) return;
        if (password == null || password.isBlank() || password.length() < 8) {
            throw new IllegalArgumentException("Для демонстрационной записи нужен пароль от 8 символов.");
        }
        Users user = new Users();
        user.setEmail(email);
        user.setRole(role);
        user.setPassword(encoder.encode(password));
        user.setIsActive(true);
        user.setCreateAt(LocalDateTime.now());
        users.save(user);
    }
}
