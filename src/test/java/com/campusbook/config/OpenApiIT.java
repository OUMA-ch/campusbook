package com.campusbook.config;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.campusbook.IntegrationTest;
import com.campusbook.security.AccountDetails;
import com.campusbook.user.Role;
import com.campusbook.user.User;
import com.campusbook.user.UserRepository;

@IntegrationTest
@Transactional
class OpenApiIT {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository userRepository;

    @ParameterizedTest
    @ValueSource(strings = {"/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs", "/v3/api-docs/swagger-config"})
    void swaggerNeedsALogin(String url) throws Exception {
        mvc.perform(get(url).accept(MediaType.TEXT_HTML)).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/swagger-ui/index.html").with(student())).andExpect(status().isOk());
    }

    @Test
    void onlyTheApiIsDescribedWithHttpBasicAndDatesItAccepts() throws Exception {
        mvc.perform(get("/v3/api-docs").with(student()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths.keys()").value(everyItem(startsWith("/api/"))))
                .andExpect(jsonPath("$.paths.keys()").value(hasItems("/api/rooms", "/api/bookings", "/api/planning")))
                .andExpect(jsonPath("$.components.securitySchemes.basic.scheme").value("basic"))
                .andExpect(jsonPath("$.security[0].basic").exists())
                .andExpect(jsonPath("$.components.schemas.BookingRequest.properties.startTime.example")
                        .value("2030-03-05T10:00"));
    }

    private RequestPostProcessor student() {
        return user(new AccountDetails(userRepository.findByEmailIgnoreCase("test-swagger@campus.test").orElseGet(
                () -> userRepository.save(new User("TEST swagger", "test-swagger@campus.test", "x", Role.ETUDIANT)))));
    }
}
