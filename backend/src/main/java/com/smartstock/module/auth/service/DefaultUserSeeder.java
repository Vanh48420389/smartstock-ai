package com.smartstock.module.auth.service;

import com.smartstock.module.auth.entity.Role;
import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotent startup seeder creating default {@code admin} and {@code staff} accounts if missing.
 */
@Component
@Order(1)
@ConditionalOnProperty(name = "app.seed.default-users-enabled", havingValue = "true", matchIfMissing = true)
public class DefaultUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DefaultUserSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public DefaultUserSeeder(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        seedIfMissing("admin", "Admin@123", "Quản trị viên Kho", Role.ADMIN);
        seedIfMissing("staff", "Staff@123", "Nhân viên Kho", Role.STAFF);
    }

    private void seedIfMissing(String username, String rawPassword, String fullName, Role role) {
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            return;
        }
        User user = new User(
                username,
                passwordEncoder.encode(rawPassword),
                fullName,
                null,
                role,
                true
        );
        userRepository.save(user);
        log.info("Seeded default user account username={} role={}", username, role);
    }
}
