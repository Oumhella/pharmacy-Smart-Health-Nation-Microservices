package com.g4.mscertificationdmia.integration;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("dev")
@RestController
@RequestMapping("/dev")
class DevS1CheckController {

    private final S1Client s1;

    DevS1CheckController(S1Client s1) {
        this.s1 = s1;
    }

    /** DEV ONLY. Not secured (the /dev chain is open): it forwards the token you pass it to S1. */
    @GetMapping("/s1-check/{aiId}")
    S1AiSystem check(@PathVariable String aiId, @RequestHeader("Authorization") String authorization) {
        return s1.get(aiId, authorization.replaceFirst("(?i)^Bearer\\s+", ""));
    }
}
