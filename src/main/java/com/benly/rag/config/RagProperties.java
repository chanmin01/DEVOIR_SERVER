package com.benly.rag.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Getter
@Setter
@Validated
@Component
@ConfigurationProperties(prefix = "rag")
public class RagProperties {

    private Set<Long> adminUserIds = new HashSet<>();

    private Map<String, Long> companyIds = new HashMap<>();

    private String embeddingApiKey = "";

    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double minSimilarity = 0.30;
}