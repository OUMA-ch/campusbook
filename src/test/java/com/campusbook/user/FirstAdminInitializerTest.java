package com.campusbook.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.campusbook.error.InvalidRequestException;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class FirstAdminInitializerTest {

    private static final String PASSWORD = "s3cret-${value}";

    @Mock
    private UserService userService;

    @Test
    void createsTheFirstAdminWithoutLoggingThePassword(CapturedOutput output) {
        run(completeEnvironment());

        verify(userService).createFirstAdmin("Zineb", "zineb@campus.test", PASSWORD);
        assertThat(output).contains("First ADMIN account created").doesNotContain(PASSWORD);
    }

    @Test
    void doesNothingWhenAnAdminExists() {
        when(userService.adminExists()).thenReturn(true);

        run(completeEnvironment());

        verify(userService, never()).createFirstAdmin(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"APP_ADMIN_NAME", "APP_ADMIN_EMAIL", "APP_ADMIN_PASSWORD"})
    void warnsAndContinuesWhenAVariableIsMissing(String missing, CapturedOutput output) {
        Map<String, String> environment = completeEnvironment();
        environment.remove(missing);

        run(environment);

        verify(userService, never()).createFirstAdmin(any(), any(), any());
        assertThat(output).contains("WARN", "No ADMIN account exists", missing).doesNotContain(PASSWORD);
    }

    @Test
    void warnsAndContinuesWhenAValueIsInvalid(CapturedOutput output) {
        doThrow(new InvalidRequestException("Email is not valid"))
                .when(userService).createFirstAdmin(any(), any(), any());

        run(completeEnvironment());

        assertThat(output).contains("First ADMIN account not created: Email is not valid")
                .doesNotContain(PASSWORD);
    }

    private void run(Map<String, String> environment) {
        new FirstAdminInitializer(userService, environment).run(null);
    }

    private static Map<String, String> completeEnvironment() {
        return new HashMap<>(Map.of(
                "APP_ADMIN_NAME", "Zineb",
                "APP_ADMIN_EMAIL", "zineb@campus.test",
                "APP_ADMIN_PASSWORD", PASSWORD));
    }
}
