package com.workledger.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class AuthWebController {

    @GetMapping("/login")
    public String login(Authentication authentication) {
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof WorkLedgerUserDetails) {
            return "redirect:/";
        }
        return "auth/login";
    }

    @GetMapping("/")
    public String home(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof WorkLedgerUserDetails details) {
            return switch (details.getRole()) {
                case ADMIN -> "redirect:/admin/dashboard";
                case MANAGER -> "redirect:/manager/dashboard";
                case EMPLOYEE -> "redirect:/dashboard";
            };
        }
        return "redirect:/login";
    }

    // Any method: the security access-denied handler forwards the original request here.
    @RequestMapping("/access-denied")
    public String accessDenied() {
        return "error/403";
    }
}
