package com.teamjayadeepika.profile.api;

import com.teamjayadeepika.profile.auth.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final AccountService accounts;
    public AdminController(AccountService accounts) { this.accounts = accounts; }
    public record CreateClient(@NotBlank @Email @Size(max = 254) String email,
                               @NotBlank @Size(max = 120) String displayName) {}

    @GetMapping("/overview")
    public AccountService.Overview overview() { return accounts.overview(); }

    @GetMapping("/clients")
    public AccountService.ClientPage clients(@RequestParam(defaultValue = "0") int page) {
        return accounts.clients(page);
    }

    @PostMapping("/clients")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountService.Invite create(@Valid @RequestBody CreateClient request) {
        return accounts.createClient(request.email(), request.displayName());
    }

    @PostMapping("/clients/{id}/invite")
    public AccountService.Invite renew(@PathVariable UUID id) { return accounts.renewInvite(id); }
}
