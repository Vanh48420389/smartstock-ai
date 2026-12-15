package com.smartstock.module.auth.service;

import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.common.security.JwtTokenProvider;
import com.smartstock.module.auth.dto.LoginRequest;
import com.smartstock.module.auth.dto.RefreshTokenRequest;
import com.smartstock.module.auth.dto.TokenResponse;
import com.smartstock.module.auth.dto.UserDto;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Handles credential login, JWT access/refresh token issuance, and active-user session lookup.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Transactional(rollbackFor = Exception.class)
    public TokenResponse login(LoginRequest request) {
        String normalizedUsername = request.username().trim();
        User user = userRepository.findByUsernameIgnoreCase(normalizedUsername)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHORIZED,
                        "Tên đăng nhập hoặc mật khẩu không chính xác"
                ));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không chính xác");
        }
        if (!user.isActive()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "Tài khoản đã bị vô hiệu hóa");
        }

        user.setLastLoginAt(OffsetDateTime.now(ZoneOffset.UTC));
        User savedUser = userRepository.save(user);
        return buildTokenResponse(savedUser);
    }

    @Transactional(readOnly = true)
    public TokenResponse refresh(RefreshTokenRequest request) {
        JwtTokenProvider.TokenClaims claims = jwtTokenProvider.parseRefreshToken(request.refreshToken().trim())
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHORIZED,
                        "Refresh token không hợp lệ hoặc đã hết hạn"
                ));

        User user = userRepository.findById(claims.userId())
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHORIZED,
                        "Tài khoản không tồn tại hoặc đã bị vô hiệu hóa"
                ));

        return buildTokenResponse(user);
    }

    @Transactional(readOnly = true)
    public UserDto getCurrentUser(Long userId) {
        User user = userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(
                        ErrorCode.UNAUTHORIZED,
                        "Phiên đăng nhập không hợp lệ hoặc tài khoản đã bị vô hiệu hóa"
                ));
        return UserDto.from(user);
    }

    private TokenResponse buildTokenResponse(User user) {
        String accessToken = jwtTokenProvider.generateAccessToken(user);
        String refreshToken = jwtTokenProvider.generateRefreshToken(user);
        return TokenResponse.of(
                accessToken,
                refreshToken,
                jwtTokenProvider.getAccessExpirationSeconds(),
                UserDto.from(user)
        );
    }
}
