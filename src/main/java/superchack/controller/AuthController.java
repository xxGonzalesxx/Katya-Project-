package superchack.controller;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record SessionUser(String email, String role) {}
    public record Csrf(String headerName, String token) {}

    @GetMapping("/csrf")
    public Csrf csrf(CsrfToken csrf) {
        return new Csrf(csrf.getHeaderName(), csrf.getToken());
    }

    @GetMapping("/me")
    public SessionUser me(Authentication authentication) {
        String role = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(name -> name.startsWith("ROLE_")).findFirst().orElseThrow();
        return new SessionUser(authentication.getName(), role.substring("ROLE_".length()));
    }
}
