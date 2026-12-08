
package com.infinitio.aivoiceplatform.aiprovider.service;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;

import com.infinitio.aivoiceplatform.stt.provider.SttProvider;
import com.infinitio.aivoiceplatform.tts.provider.TtsProvider;
import com.infinitio.aivoiceplatform.llm.provider.LlmProvider;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AiProviderRegistryService {

    private final List<SttProvider> sttProviders;
    private final List<LlmProvider> llmProviders;
    private final List<TtsProvider> ttsProviders;

    public Map<String, List<Map<String, Object>>> getRegisteredProviders() {

        Map<String, List<Map<String, Object>>> result = new TreeMap<>();

        result.put("STT", sttProviders.stream()
                .map(provider -> Map.<String, Object>of(
                        "provider", provider.getProviderCode(),
                        "registered", true,
                        "configured", provider.isAvailable()
                ))
                .toList());

        result.put("LLM", llmProviders.stream()
                .map(provider -> Map.<String, Object>of(
                        "provider", provider.getProviderCode(),
                        "registered", true,
                        "configured", provider.isAvailable()
                ))
                .toList());

        result.put("TTS", ttsProviders.stream()
                .map(provider -> Map.<String, Object>of(
                        "provider", provider.getProviderCode(),
                        "registered", true,
                        "configured", provider.isAvailable()
                ))
                .toList());

        return result;
    }
}
