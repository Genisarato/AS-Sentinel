package com.assentinel.core.infrastructure.adapter.in.rest;

import com.assentinel.core.infrastructure.adapter.in.rest.dto.CreateUserRequest;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.UserResponse;
import com.assentinel.core.infrastructure.security.UserAccountService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
public class AdminUserController {

    private final UserAccountService userAccountService;

    public AdminUserController(UserAccountService userAccountService) {
        this.userAccountService = userAccountService;
    }

    @PostMapping
    public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(
                userAccountService.createUser(request.username(), request.password(), request.role())));
    }
}
