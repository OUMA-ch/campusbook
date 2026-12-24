package com.campusbook.user;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.campusbook.error.ConflictException;
import com.campusbook.error.InvalidRequestException;

/** Creates the first admin at startup from environment variables, if there is no admin yet. */
@Component
@Order(FirstAdminInitializer.ORDER)
public class FirstAdminInitializer implements ApplicationRunner {

    /** The demo data comes after, so a real first admin is never replaced by the demo one. */
    public static final int ORDER = 0;

    static final String NAME = "APP_ADMIN_NAME";
    static final String EMAIL = "APP_ADMIN_EMAIL";
    static final String PASSWORD = "APP_ADMIN_PASSWORD";

    private static final Logger log = LoggerFactory.getLogger(FirstAdminInitializer.class);

    private final UserService userService;
    private final Map<String, String> environment;

    /**
     * Reads the real environment instead of using @Value: Spring would try to resolve a password
     * containing "${...}" as a placeholder, and could print it in an error.
     */
    @Autowired
    public FirstAdminInitializer(UserService userService) {
        this(userService, System.getenv());
    }

    FirstAdminInitializer(UserService userService, Map<String, String> environment) {
        this.userService = userService;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userService.adminExists()) {
            return;
        }
        if (isMissing(NAME) || isMissing(EMAIL) || isMissing(PASSWORD)) {
            log.warn("No ADMIN account exists. Set {}, {} and {}, then restart to create the first one.",
                    NAME, EMAIL, PASSWORD);
            return;
        }
        try {
            userService.createFirstAdmin(environment.get(NAME), environment.get(EMAIL),
                    environment.get(PASSWORD));
            log.info("First ADMIN account created. {} can now be removed from the environment.", PASSWORD);
        } catch (InvalidRequestException | ConflictException ex) {
            log.warn("First ADMIN account not created: {}", ex.getMessage());
        }
    }

    private boolean isMissing(String variable) {
        String value = environment.get(variable);
        return value == null || value.isBlank();
    }
}
