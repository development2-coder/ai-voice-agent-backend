
package com.infinitio.aivoiceplatform.aiprovider.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.infinitio.aivoiceplatform.aiprovider.service.AiProviderRegistryService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/ai-provider-diagnostics")
@RequiredArgsConstructor
public class AiProviderDiagnosticController {

    private final AiProviderRegistryService registryService;

    @GetMapping("/registered")
    public ResponseEntity<Map<String, Object>> getRegisteredProviders() {

        return ResponseEntity.ok(
                Map.of(
                        "success", true,
                        "providers",
                        registryService.getRegisteredProviders()
                )
        );
    }
}
