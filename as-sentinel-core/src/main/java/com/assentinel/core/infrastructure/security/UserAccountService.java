package com.assentinel.core.infrastructure.security;

import com.assentinel.core.infrastructure.adapter.out.persistence.JpaUserRepository;
import com.assentinel.core.infrastructure.adapter.out.persistence.UserEntity;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
public class UserAccountService implements UserDetailsService {

    private final JpaUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserAccountService(JpaUserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return userRepository.findByUsername(normalizeUsername(username))
                .filter(UserEntity::isEnabled)
                .map(UserPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("Invalid username or password"));
    }

    @Transactional
    public UserEntity createUser(String username, String password, GlobalRole role) {
        String normalizedUsername = normalizeUsername(username);
        validatePassword(password);
        if (userRepository.findByUsername(normalizedUsername).isPresent()) {
            throw new IllegalArgumentException("Username is already in use");
        }

        return userRepository.save(new UserEntity(
                UUID.randomUUID(),
                normalizedUsername,
                passwordEncoder.encode(password),
                role,
                true,
                Instant.now()));
    }

    @Transactional
    public UserEntity ensureBootstrapAdmin(String username, String password) {
        String normalizedUsername = normalizeUsername(username);
        validatePassword(password);
        return userRepository.findByUsername(normalizedUsername)
                .map(existing -> {
                    if (existing.getRole() != GlobalRole.ADMIN) {
                        throw new IllegalStateException(
                                "Bootstrap admin username already belongs to a non-admin account");
                    }
                    return existing;
                })
                .orElseGet(() -> createUser(normalizedUsername, password, GlobalRole.ADMIN));
    }

    public UserEntity getByUsername(String username) {
        return userRepository.findByUsername(normalizeUsername(username))
                .orElseThrow(() -> new UsernameNotFoundException("User account does not exist"));
    }

    public UserEntity getById(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new UsernameNotFoundException("User account does not exist"));
    }

    private String normalizeUsername(String username) {
        if (username == null) {
            throw new IllegalArgumentException("Username must not be blank");
        }
        String normalized = username.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9][a-z0-9._-]{2,99}")) {
            throw new IllegalArgumentException(
                    "Username must be 3-100 characters and use letters, numbers, '.', '_' or '-'");
        }
        return normalized;
    }

    private void validatePassword(String password) {
        if (password == null
                || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                    "Password must be at least 12 characters and no more than 72 UTF-8 bytes");
        }
    }
}
