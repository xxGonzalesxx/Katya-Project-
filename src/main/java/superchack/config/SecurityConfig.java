package superchack.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.web.SecurityFilterChain;
import superchack.repository.UserRepository;

@Configuration
public class SecurityConfig {
    @Bean
    UserDetailsService accounts(UserRepository accounts) {
        return email -> accounts.findByEmail(email)
                .map(account -> User.withUsername(account.getEmail())
                        .password(account.getPassword()).roles(account.getRole().name())
                        .disabled(!Boolean.TRUE.equals(account.getIsActive())).build())
                .orElseThrow(() -> new UsernameNotFoundException(email));
    }

    @Bean
    SecurityFilterChain web(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(access -> access
                        .requestMatchers(HttpMethod.GET, "/api/news", "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/registration", "/api/registration/confirm").permitAll()
                        .requestMatchers("/api/housing/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/housing/**").hasRole("STUDENT")
                        .requestMatchers("/api/news", "/api/news/**", "/api/users", "/api/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .formLogin(login -> login.loginProcessingUrl("/api/auth/login").usernameParameter("email")
                        .successHandler((req, res, auth) -> res.setStatus(204))
                        .failureHandler((req, res, error) -> res.setStatus(401)))
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
                .exceptionHandling(errors -> errors.authenticationEntryPoint((req, res, error) -> res.setStatus(401)))
                .requestCache(cache -> cache.disable())
                .build();
    }
}
