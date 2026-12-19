package com.assentinel.core.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class BootstrapAdminInitializer implements ApplicationRunner {

    private final UserAccountService userAccountService;
    private final String username;
    private final String password;

    public BootstrapAdminInitializer(
        UserAccountService userAccountService,
        @Value("${as-sentinel.bootstrap-admin.username:}") String username,
        @Value("${as-sentinel.bootstrap-admin.password:}") String password
    ) {
        this.userAccountService = userAccountService;
        this.username = username;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        boolean hasUsername = username != null && !username.isBlank();
        boolean hasPassword = password != null && !password.isBlank();
        if (hasUsername != hasPassword) {
            throw new IllegalStateException(
                    "Set both AS_SENTINEL_BOOTSTRAP_ADMIN_USERNAME and AS_SENTINEL_BOOTSTRAP_ADMIN_PASSWORD");
        }
        if (hasUsername) {
            userAccountService.ensureBootstrapAdmin(username, password);
        }
    }
}
