package com.teamjayadeepika.profile.api;

import com.teamjayadeepika.profile.auth.AccountService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AccountService accounts;
    public AuthController(AccountService accounts) { this.accounts = accounts; }
    public record CsrfResponse(String token, String headerName) {}
    public record ActivationRequest(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token,
                                    @NotBlank @Size(min = 14, max = 72) String password) {}

    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getToken(), token.getHeaderName());
    }

    @GetMapping("/me")
    public AccountService.Identity me(Principal principal) { return accounts.identity(principal.getName()); }

    @PostMapping("/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void activate(@Valid @RequestBody ActivationRequest request) {
        accounts.activate(request.token(), request.password());
    }
}
