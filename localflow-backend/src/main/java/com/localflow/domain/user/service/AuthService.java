package com.localflow.domain.user.service;

import com.localflow.domain.project.repository.ProjectRepository;
import com.localflow.domain.user.dto.AuthResponse;
import com.localflow.domain.user.dto.LoginRequest;
import com.localflow.domain.user.dto.RegisterRequest;
import com.localflow.domain.user.dto.UserResponse;
import com.localflow.domain.user.entity.UserAccount;
import com.localflow.domain.user.repository.UserAccountRepository;
import com.localflow.global.error.CustomException;
import com.localflow.global.error.ErrorCode;
import com.localflow.global.security.CurrentUserService;
import com.localflow.global.security.JwtService;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AuthService {
    private final UserAccountRepository userRepository;
    private final ProjectRepository projectRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final CurrentUserService currentUserService;

    public AuthService(UserAccountRepository userRepository, ProjectRepository projectRepository,
                       PasswordEncoder passwordEncoder, JwtService jwtService,
                       CurrentUserService currentUserService) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new CustomException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        boolean firstUser = userRepository.count() == 0;
        UserAccount user = userRepository.save(UserAccount.create(email, request.displayName(),
                passwordEncoder.encode(request.password())));
        if (firstUser) projectRepository.assignOwnerToUnowned(user);
        return session(user);
    }

    public AuthResponse login(LoginRequest request) {
        UserAccount user = userRepository.findByEmailIgnoreCase(request.email().strip())
                .orElseThrow(() -> new CustomException(ErrorCode.INVALID_CREDENTIALS));
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new CustomException(ErrorCode.INVALID_CREDENTIALS);
        }
        return session(user);
    }

    public UserResponse me() {
        String userId = currentUserService.require().id();
        return UserResponse.from(userRepository.findById(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.AUTHENTICATION_REQUIRED)));
    }

    private AuthResponse session(UserAccount user) {
        return new AuthResponse(jwtService.issue(user), "Bearer", jwtService.expiresInSeconds(),
                UserResponse.from(user));
    }
}
