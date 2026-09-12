package com.stockpilot.app.user.service;

import com.stockpilot.app.common.exception.DuplicateResourceException;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.user.dto.CreateUserRequest;
import com.stockpilot.app.user.dto.UpdateUserRequest;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import com.stockpilot.app.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User lifecycle management. Password hashing happens here; callers pass raw
 * passwords and never see the hash.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public User createUser(CreateUserRequest request) {
        return create(request.fullName(), request.email(), request.password(), request.role());
    }

    @Transactional
    public User create(String fullName, String email, String rawPassword, Role role) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateResourceException("User", "email", email);
        }
        User user = User.builder()
                .fullName(fullName)
                .email(email.toLowerCase())
                .passwordHash(passwordEncoder.encode(rawPassword))
                .role(role)
                .active(true)
                .build();
        User saved = userRepository.save(user);
        log.info("Created user id={} email={} role={}", saved.getId(), saved.getEmail(), role);
        return saved;
    }

    @Transactional(readOnly = true)
    public User getById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", id));
    }

    @Transactional(readOnly = true)
    public User getByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));
    }

    @Transactional(readOnly = true)
    public Page<User> list(Role role, Pageable pageable) {
        return role != null ? userRepository.findByRole(role, pageable) : userRepository.findAll(pageable);
    }

    @Transactional
    public User update(Long id, UpdateUserRequest request) {
        User user = getById(id);
        if (request.fullName() != null) {
            user.setFullName(request.fullName());
        }
        if (request.role() != null) {
            user.setRole(request.role());
        }
        if (request.active() != null) {
            user.setActive(request.active());
        }
        log.info("Updated user id={}", id);
        return user;
    }

    @Transactional
    public User setActive(Long id, boolean active) {
        User user = getById(id);
        user.setActive(active);
        log.info("Set user id={} active={}", id, active);
        return user;
    }
}
