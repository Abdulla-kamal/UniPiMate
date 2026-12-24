package com.example.unimate.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Check how the error handler responds without connecting to a database.
class ApiExceptionHandlerTests {
    // Require one field so a missing value triggers validation.
    record Input(@NotBlank String name) {}

    // Use a small test controller to exercise both validation and database errors.
    @TestComponent
    @RestController
    static class TestController {
        // Valid input reaches a simulated duplicate key error containing private details.
        @PostMapping("/validate")
        void validate(@Valid @RequestBody Input input) {
            throw new DuplicateKeyException("sensitive database detail");
        }
    }

    // Attach the application's real exception handler to the test controller.
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController())
            .setControllerAdvice(new ApiExceptionHandler()).build();

    // Check the invalid field name and the separate malformed JSON response.
    @Test
    void returnsStructuredValidationErrors() throws Exception {
        mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields[0]").value("name"));
        mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // A conflict must return 409 without disclosing the database error text.
    @Test
    void conflictsDoNotLeakDatabaseDetails() throws Exception {
        mvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ada\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().string(not(containsString("sensitive"))));
    }
}
