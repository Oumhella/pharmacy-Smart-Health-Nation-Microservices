package com.g4.msaigrc.api;

import com.g4.msaigrc.api.dto.NotificationResponse;
import com.g4.msaigrc.service.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController
@RequestMapping("/api/v1/ai-grc/notifications")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {
    private final NotificationService service;
    public NotificationController(NotificationService service) { this.service = service; }
    @GetMapping public List<NotificationResponse> list(@RequestParam(defaultValue="false") boolean unread,
            @AuthenticationPrincipal Jwt jwt) { return service.list(jwt.getClaimAsString("uid"), unread); }
    @PostMapping("/{id}/read") public NotificationResponse markRead(@PathVariable UUID id,
            @AuthenticationPrincipal Jwt jwt) { return service.markRead(id, jwt.getClaimAsString("uid")); }
}
