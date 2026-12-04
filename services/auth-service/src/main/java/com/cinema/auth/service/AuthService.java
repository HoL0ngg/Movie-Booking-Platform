package com.cinema.auth.service; // 8.1

import java.nio.charset.StandardCharsets; // 8.2
import java.time.Instant;
import java.util.List; // 8.3
import java.util.Locale; // 8.4
import java.util.UUID; // 8.5

import org.springframework.dao.DataIntegrityViolationException; // 8.6
import org.springframework.http.HttpStatus; // 8.7
import org.springframework.security.crypto.password.PasswordEncoder; // 8.8
import org.springframework.stereotype.Service; // 8.9
import org.springframework.transaction.annotation.Transactional; // 8.10

import com.cinema.auth.config.JwtProperties; // 8.11
import com.cinema.auth.dto.ChangePasswordRequest;
import com.cinema.auth.dto.CinemaManagerAccountResponse;
import com.cinema.auth.dto.CreateCinemaManagerRequest;
import com.cinema.auth.dto.GoogleLoginRequest;
import com.cinema.auth.dto.LoginRequest; // 8.12
import com.cinema.auth.dto.MeResponse; // 8.13
import com.cinema.auth.dto.OtpChallengeResponse;
import com.cinema.auth.dto.OtpVerifyRequest;
import com.cinema.auth.dto.RefreshRequest; // 8.14
import com.cinema.auth.dto.RegisterRequest;
import com.cinema.auth.dto.SetPasswordRequest; // 8.15
import com.cinema.auth.dto.TokenResponse; // 8.16
import com.cinema.auth.entity.RefreshSessionEntity; // 8.17
import com.cinema.auth.entity.RoleEntity; // 8.18
import com.cinema.auth.entity.UserEntity; // 8.19
import com.cinema.auth.entity.UserRoleEntity; // 8.20
import com.cinema.auth.exception.AuthException; // 8.21 Vi phạm unique/FK ở DB
import com.cinema.auth.repository.RefreshSessionRepository; // 8.22
import com.cinema.auth.repository.RoleRepository; // 8.23
import com.cinema.auth.repository.UserRepository; // 8.24
import com.cinema.auth.repository.UserRoleRepository;
@Service // 8.26 Bean chứa logic nghiệp vụ
public class AuthService { // 8.27

    private static final String DEFAULT_ROLE = "CUSTOMER"; // 8.28 Role gán khi đăng ký
    private static final String ACTIVE = "ACTIVE"; // 8.29 Khớp CHECK status ở DB

    private final UserRepository userRepository; // 8.30
    private final RoleRepository roleRepository; // 8.31
    private final UserRoleRepository userRoleRepository; // 8.32
    private final RefreshSessionRepository refreshSessionRepository; // 8.33
    private final PasswordEncoder passwordEncoder; // 8.34
    private final JwtService jwtService; // 8.35
    private final TokenHasher tokenHasher; // 8.36
    private final JwtProperties jwtProperties; // 8.37
    private final OtpService otpService;                    // THÊM LẠI
    private final GoogleTokenVerifier googleTokenVerifier; 

    public AuthService(UserRepository userRepository, RoleRepository roleRepository, // 8.38 Constructor injection
                       UserRoleRepository userRoleRepository, RefreshSessionRepository refreshSessionRepository, // 8.39
                       PasswordEncoder passwordEncoder, JwtService jwtService, // 8.40
                       TokenHasher tokenHasher, JwtProperties jwtProperties, GoogleTokenVerifier googleTokenVerifier, OtpService otpService) { // 8.41
        this.userRepository = userRepository; // 8.42
        this.roleRepository = roleRepository; // 8.43
        this.userRoleRepository = userRoleRepository; // 8.44
        this.refreshSessionRepository = refreshSessionRepository; // 8.45
        this.passwordEncoder = passwordEncoder; // 8.46
        this.jwtService = jwtService; // 8.47
        this.tokenHasher = tokenHasher; // 8.48
        this.jwtProperties = jwtProperties; // 8.49
        this.googleTokenVerifier = googleTokenVerifier;
        this.otpService = otpService;       
    }
    
    // ===== REGISTER + OTP (đăng ký bằng email) =====

    public OtpChallengeResponse registerRequestOtp(RegisterRequest request) { // B1
        String normalized = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailNormalized(normalized)) { // báo trùng sớm, khỏi gửi mail vô ích
            throw emailTaken();
        }
        String passwordHash = passwordEncoder.encode(request.password()); // hash ngay, Redis không giữ mật khẩu thô
        return otpService.issue(OtpService.Purpose.REGISTER, normalized, passwordHash);
    }

    @Transactional
    public TokenResponse registerVerifyOtp(OtpVerifyRequest request) { // B2
        String normalized = request.email().trim().toLowerCase(Locale.ROOT);
        String passwordHash = otpService.verify(OtpService.Purpose.REGISTER, normalized, request.otp());
        if (passwordHash == null) { // có code nhưng mất payload → coi như hết hạn
            throw new AuthException(HttpStatus.BAD_REQUEST, "OTP_EXPIRED", "Code expired. Please request a new one.");
        }
        return createCustomer(normalized, passwordHash);
    }

    private TokenResponse createCustomer(String normalized, String passwordHash) {
        if (userRepository.existsByEmailNormalized(normalized)) throw emailTaken();
        RoleEntity role = roleRepository.findByCode(DEFAULT_ROLE)
                .orElseThrow(() -> new IllegalStateException("Role CUSTOMER chưa được seed"));
        Instant now = Instant.now();
        UserEntity user = new UserEntity(UUID.randomUUID(), normalized, normalized, passwordHash,
                null, ACTIVE, now); // null = chưa gắn Google (khác bản cũ: constructor mới có thêm googleSub)
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw emailTaken();
        }
        userRoleRepository.save(new UserRoleEntity(user.getId(), role.getId(), now));
        return issueTokens(user, List.of(DEFAULT_ROLE), now);
    }

        // ===== GOOGLE SIGN-IN (đăng ký + đăng nhập gộp một) =====
    @Transactional
    public TokenResponse loginWithGoogle(GoogleLoginRequest request) {
        GoogleTokenVerifier.GoogleProfile g = googleTokenVerifier.verify(request.idToken()); // [A1] verify chữ ký, hạn, iss, aud
        if (!g.emailVerified()) { // [A2] chỉ tin email Google đã xác minh
            throw new AuthException(HttpStatus.UNAUTHORIZED, "GOOGLE_EMAIL_NOT_VERIFIED", "Google email is not verified.");
        }
        String normalized = g.email().trim().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();

        UserEntity user = userRepository.findByGoogleSub(g.sub())                  // [A3] ưu tiên tìm theo sub
                .or(() -> userRepository.findByEmailNormalized(normalized))        // [A4] chưa có sub thì tìm theo email (tài khoản cũ)
                .orElse(null);

        if (user == null) { // [A5] chưa có tài khoản → ĐĂNG KÝ
            RoleEntity role = roleRepository.findByCode(DEFAULT_ROLE)
                    .orElseThrow(() -> new IllegalStateException("Role CUSTOMER chưa được seed"));
            user = new UserEntity(UUID.randomUUID(), normalized, normalized, UserEntity.NO_PASSWORD, g.sub(), ACTIVE, now);
            try {
                userRepository.saveAndFlush(user);
            } catch (DataIntegrityViolationException ex) { // 2 request song song cùng email/sub
                throw emailTaken();
            }
            userRoleRepository.save(new UserRoleEntity(user.getId(), role.getId(), now));
            return issueTokens(user, List.of(DEFAULT_ROLE), now);
        }

        if (!ACTIVE.equals(user.getStatus())) { // [A6] tài khoản bị khóa
            throw new AuthException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Account is disabled.");
        }
        if (user.getGoogleSub() == null) user.linkGoogle(g.sub(), now); // [A7] tài khoản cũ cùng email → gắn Google vào
        return issueTokens(user, roleRepository.findCodesByUserId(user.getId()), now); // [A8] cấp access + refresh token (hàm có sẵn)
    }

        private UserEntity authenticate(LoginRequest request) { // email + mật khẩu (code cũ của login)
        return userRepository.findByEmailNormalized(request.email().trim().toLowerCase(Locale.ROOT))
                .filter(found -> ACTIVE.equals(found.getStatus()))
                .filter(found -> found.hasPassword()
                        && passwordEncoder.matches(request.password(), found.getPasswordHash()))
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                        "Email or password is incorrect."));
    }

    @Transactional // đăng nhập thường: không cần OTP
    public TokenResponse login(LoginRequest request) {
        UserEntity user = authenticate(request);
        return issueTokens(user, roleRepository.findCodesByUserId(user.getId()), Instant.now());
    }

    @Transactional(noRollbackFor = AuthException.class) // 8.74 Giữ việc thu hồi session dù ném AuthException
    public TokenResponse refresh(RefreshRequest request) { // 8.75
        Instant now = Instant.now(); // 8.76
        RefreshSessionEntity session = refreshSessionRepository.findByTokenHash(tokenHasher.hash(request.refreshToken())) // 8.77 Tìm theo hash, có khóa dòng
                .orElseThrow(this::tokenInvalid); // 8.78 Không tìm thấy → 401
        if (session.getRevokedAt() != null) { // 8.79 Token đã thu hồi mà bị dùng lại = replay
            refreshSessionRepository.revokeAllActiveByUserId(session.getUserId(), now); // 8.80 Thu hồi mọi session còn hiệu lực của user
            throw tokenInvalid(); // 8.81
        }
        if (!session.getExpiresAt().isAfter(now)) { // 8.82 Hết hạn
            throw tokenInvalid(); // 8.83
        }
        UserEntity user = userRepository.findById(session.getUserId()) // 8.84
                .filter(found -> ACTIVE.equals(found.getStatus())) // 8.85
                .orElseThrow(this::tokenInvalid); // 8.86
        session.revoke(now); // 8.87 Rotation: thu hồi token cũ (JPA tự UPDATE khi commit)
        return issueTokens(user, roleRepository.findCodesByUserId(user.getId()), now); // 8.88 Cấp cặp token mới
    }

    @Transactional // 8.89
    public void logout(UUID userId, String refreshToken) { // 8.90
        refreshSessionRepository.findByTokenHash(tokenHasher.hash(refreshToken)) // 8.91
                .filter(session -> session.getUserId().equals(userId)) // 8.92 Chỉ thu hồi session của chính mình
                .filter(session -> session.getRevokedAt() == null) // 8.93 Đã thu hồi rồi thì bỏ qua
                .ifPresent(session -> session.revoke(Instant.now())); // 8.94 Idempotent: không có cũng không lỗi
    }

    @Transactional(readOnly = true) // 8.95 Chỉ đọc
    public MeResponse me(UUID userId) { // 8.96
        UserEntity user = userRepository.findById(userId) // 8.97
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "Authentication is required.")); // 8.98 Token hợp lệ nhưng user đã bị xóa
        return new MeResponse(user.getId().toString(), user.getEmail(), roleRepository.findCodesByUserId(userId), user.hasPassword(), user.getGoogleSub() != null);
    }

    @Transactional(readOnly = true)
    public List<CinemaManagerAccountResponse> listCinemaManagers() {
        return userRepository.findAllById(roleRepository.findUserIdsByRoleCode("CINEMA_MANAGER")).stream()
                .map(user -> new CinemaManagerAccountResponse(user.getId().toString(), user.getEmail()))
                .sorted(java.util.Comparator.comparing(CinemaManagerAccountResponse::email))
                .toList();
    }

    @Transactional
    public CinemaManagerAccountResponse createCinemaManager(CreateCinemaManagerRequest request) {
        if (request.temporaryPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "The temporary password must not exceed 72 UTF-8 bytes.");
        }
        String normalized = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailNormalized(normalized)) throw emailTaken();
        RoleEntity role = roleRepository.findByCode("CINEMA_MANAGER")
                .orElseThrow(() -> new IllegalStateException("Role CINEMA_MANAGER is not seeded"));
        Instant now = Instant.now();
        UserEntity user = new UserEntity(UUID.randomUUID(), normalized, normalized,
                passwordEncoder.encode(request.temporaryPassword()), null, ACTIVE, now);
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw emailTaken();
        }
        userRoleRepository.saveAndFlush(new UserRoleEntity(user.getId(), role.getId(), now));
        return new CinemaManagerAccountResponse(user.getId().toString(), user.getEmail());
    }

    @Transactional(readOnly = true) // 8.100
    public String emailOf(UUID userId) { // 8.101 Dành cho service nội bộ (notification)
        return userRepository.findById(userId) // 8.102
                .map(UserEntity::getEmail) // 8.103 Chỉ lấy email, không lộ field khác
                .orElseThrow(() -> new AuthException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User was not found.")); // 8.104
    }

    private TokenResponse issueTokens(UserEntity user, List<String> roles, Instant now) { // 8.105 Dùng chung cho register/login/refresh
        String accessToken = jwtService.createAccessToken(user.getId(), user.getEmail(), roles, now); // 8.106
        String refreshToken = tokenHasher.newToken(); // 8.107 Chuỗi ngẫu nhiên trả cho client
        refreshSessionRepository.save(new RefreshSessionEntity(UUID.randomUUID(), user.getId(), // 8.108 DB chỉ lưu hash
                tokenHasher.hash(refreshToken), now.plus(jwtProperties.refreshTtl()), now)); // 8.109
        return new TokenResponse(accessToken, refreshToken, "Bearer", jwtProperties.accessTtl().toSeconds()); // 8.110
    }

    private AuthException emailTaken() { // 8.111
        return new AuthException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "Email is already registered."); // 8.112
    }

    private AuthException tokenInvalid() { // 8.113
        return new AuthException(HttpStatus.UNAUTHORIZED, "TOKEN_INVALID", "Token is invalid or expired."); // 8.114
    }

    @Transactional
    public TokenResponse changePassword(UUID userId, ChangePasswordRequest request) {
        UserEntity user = userRepository.findById(userId)
                .filter(found -> ACTIVE.equals(found.getStatus()))
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED,
                        "AUTHENTICATION_REQUIRED", "Authentication is required."));
        if (!user.hasPassword()) {
            throw new AuthException(HttpStatus.CONFLICT,
                    "PASSWORD_NOT_SET", "This account has no password yet. Use set-password.");
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new AuthException(HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENT_PASSWORD", "Current password is incorrect.");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new AuthException(HttpStatus.BAD_REQUEST,
                    "PASSWORD_UNCHANGED", "New password must be different.");
        }
        Instant now = Instant.now();
        user.changePassword(passwordEncoder.encode(request.newPassword()), now);
        userRepository.saveAndFlush(user); // flush trước: revokeAll... có clearAutomatically sẽ xóa persistence context
        refreshSessionRepository.revokeAllActiveByUserId(userId, now); // đăng xuất mọi thiết bị
        return issueTokens(user, roleRepository.findCodesByUserId(userId), now); // thiết bị này vẫn đăng nhập
    }

    
    @Transactional
    public TokenResponse setPassword(UUID userId, SetPasswordRequest request) {
        UserEntity user = userRepository.findById(userId)
                .filter(found -> ACTIVE.equals(found.getStatus()))
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED,
                        "AUTHENTICATION_REQUIRED", "Authentication is required."));
        if (user.hasPassword()) {
            throw new AuthException(HttpStatus.CONFLICT,
                    "PASSWORD_ALREADY_SET", "Use change-password instead.");
        }
        Instant now = Instant.now();
        user.changePassword(passwordEncoder.encode(request.newPassword()), now);
        userRepository.saveAndFlush(user);
        refreshSessionRepository.revokeAllActiveByUserId(userId, now);
        return issueTokens(user, roleRepository.findCodesByUserId(userId), now);
    }
}
