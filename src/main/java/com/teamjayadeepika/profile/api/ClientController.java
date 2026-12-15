package com.teamjayadeepika.profile.api;

import com.teamjayadeepika.profile.auth.AccountService;
import java.security.Principal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/client")
public class ClientController {
    private final AccountService accounts;
    public ClientController(AccountService accounts) { this.accounts = accounts; }
    @GetMapping("/profile")
    public AccountService.Identity profile(Principal principal) { return accounts.identity(principal.getName()); }
}
