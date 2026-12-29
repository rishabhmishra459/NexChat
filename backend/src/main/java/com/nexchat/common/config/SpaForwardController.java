package com.nexchat.common.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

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
