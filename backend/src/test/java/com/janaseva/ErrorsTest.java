package com.janaseva;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ErrorsTest {
    record Input(@NotBlank String value) {}
    @RestController
    static class Fixture {
        @PostMapping("/fixture")
        void handle(@Valid @RequestBody Input input) {
            throw new IllegalStateException(input.value());
        }
    }
    @Test void sanitizes() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new Fixture()).setControllerAdvice(new Errors()).build();
        mvc.perform(post("/fixture").contentType("application/json").content("{\"value\":\"\"}"))
            .andExpect(status().isBadRequest()).andExpect(content().string("{\"status\":400}"));
        mvc.perform(post("/fixture").contentType("application/json").content("{\"value\":\"private-fixture\"}"))
            .andExpect(status().isInternalServerError()).andExpect(content().string("{\"status\":500}"));
    }
}
