package com.healthmanager.service;

public interface AiProviderClient {
    String chat(String systemPrompt, String question, String context);
}
