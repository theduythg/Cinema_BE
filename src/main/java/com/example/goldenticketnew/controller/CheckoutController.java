package com.example.goldenticketnew.controller;

import com.example.goldenticketnew.security.CurrentUser;
import com.example.goldenticketnew.security.UserPrincipal;
import com.example.goldenticketnew.service.payment.CheckoutService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@CrossOrigin("*")
@RestController
@RequestMapping("/api/checkout")
@RequiredArgsConstructor
public class CheckoutController {
    private final CheckoutService checkout;

    @PostMapping
    public CheckoutService.Launch start(@CurrentUser UserPrincipal user, @RequestBody CheckoutService.Request request,
                                        @RequestHeader(value = "Origin", required = false) String origin) {
        return checkout.start(user.getId(), request, origin);
    }

    @PostMapping("/{orderId}/confirm")
    public CheckoutService.Result confirm(@CurrentUser UserPrincipal user, @PathVariable String orderId) {
        return checkout.confirm(user.getId(), orderId);
    }
}
