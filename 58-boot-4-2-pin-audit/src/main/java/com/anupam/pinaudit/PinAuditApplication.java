package com.anupam.pinaudit;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
public class PinAuditApplication {

    public static void main(String[] args) {
        SpringApplication.run(PinAuditApplication.class, args);
    }

    @RestController
    static class RedirectController {
        @GetMapping("/old")
        void old(HttpServletResponse response) throws IOException {
            response.sendRedirect("/new");
        }

        @GetMapping("/new")
        String current() {
            return "new";
        }
    }
}
