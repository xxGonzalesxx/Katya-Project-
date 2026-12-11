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
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;

@Component
@Profile("demo")
public class DemoAccounts implements CommandLineRunner {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String adminPassword;
    private final String studentPassword;

    private final Path credentialsDir;

    public DemoAccounts(UserRepository users, PasswordEncoder encoder,
                        @Value("${demo.admin.password:}") String adminPassword,
                        @Value("${demo.student.password:}") String studentPassword,
                        @Value("${demo.credentials-dir:${user.home}/.config/dormhub/demo}") Path credentialsDir) {
        this.credentialsDir = credentialsDir;
        this.users = users;
        this.encoder = encoder;
        this.adminPassword = adminPassword;
        this.studentPassword = studentPassword;
    }

    @Override
    @Transactional
    public void run(String... args) throws IOException {
        create("admin@dormhub.test", adminPassword, Role.ADMIN);
        create("student@dormhub.test", studentPassword, Role.STUDENT);
    }

    private void create(String email, String password, Role role) throws IOException {
        if (users.findByEmail(email).isPresent()) return;
        if (password.isEmpty()) password = generatedPassword(role);
        if (password.isBlank() || password.length() < 8) {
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

    private String generatedPassword(Role role) throws IOException {
        var privateDirectory = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));
        Files.createDirectories(credentialsDir, privateDirectory);
        Path file = credentialsDir.resolve(role.name().toLowerCase(java.util.Locale.ROOT) + ".password");
        if (!Files.exists(file)) {
            var privateFile = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
            Path temporary = Files.createTempFile(credentialsDir, ".creating-", ".tmp", privateFile);
            try {
                byte[] bytes = new byte[24];
                new SecureRandom().nextBytes(bytes);
                Files.writeString(temporary, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) + "\n");
                try {
                    Files.createLink(file, temporary);
                } catch (FileAlreadyExistsException ignored) {
                    // A concurrent startup already published its complete file.
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
        return Files.readString(file).strip();
    }
}
