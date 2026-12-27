package com.nexchat.common.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Forwards React SPA client-side routes to index.html when frontend static files
 * are bundled inside the Spring Boot jar (single-URL deployment).
 */
@Controller
public class SpaForwardController {

    @GetMapping({
            "/",
            "/login",
            "/register",
            "/forgot-password",
            "/reset-password",
            "/verify-email",
            "/chat",
            "/calls",
            "/ai",
            "/profile",
            "/settings",
            "/security",
            "/admin"
    })
    public String forward() {
        return "forward:/index.html";
    }
}
