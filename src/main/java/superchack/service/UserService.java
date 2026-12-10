package superchack.service;

import org.springframework.dao.DataIntegrityViolationException;
import java.sql.SQLException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import superchack.dto.UserRequest;
import superchack.dto.UserResponse;
import superchack.entity.Role;
import superchack.entity.Users;
import superchack.repository.UserRepository;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public List<UserResponse> findAll() {
        return userRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    private UserResponse toResponse(Users user) {
        return new UserResponse(
                user.getUserId(),
                user.getEmail(),
                user.getRole(),
                user.getIsActive()
        );
    }

    @Transactional
    public UserResponse create(UserRequest request) {
        Users user = new Users();
        user.setEmail(request.email());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(Role.STUDENT);
        user.setIsActive(true);
        user.setCreateAt(LocalDateTime.now());

        try {
            return toResponse(userRepository.saveAndFlush(user));
        } catch (DataIntegrityViolationException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Адрес уже зарегистрирован", ex);
            }
            throw ex;
        }
    }

}
