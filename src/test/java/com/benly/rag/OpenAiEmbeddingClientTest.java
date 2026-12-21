package com.benly.rag.client;

import com.benly.global.exception.BusinessException;
import com.benly.rag.config.RagProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static com.benly.rag.exception.RagErrorCode.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class OpenAiEmbeddingClientTest {

    private RagProperties properties;
    private MockRestServiceServer server;
    private OpenAiEmbeddingClient client;

    @BeforeEach
    void setup() {
        properties = new RagProperties();
        properties.setEmbeddingApiKey("test-key");

        RestClient.Builder builder =
                RestClient.builder();

        server = MockRestServiceServer
                .bindTo(builder)
                .build();

        client = new OpenAiEmbeddingClient(
                properties,
                builder.build()
        );
    }

    private String vector(int first) {
        return "["
                + first
                + ",0".repeat(
                OpenAiEmbeddingClient.DIMENSIONS - 1
        )
                + "]";
    }

    @Test
    void restoresInputOrderUsingResponseIndex() {
        String response = """
                {
                  "model": "text-embedding-3-small",
                  "data": [
                    {"index": 1, "embedding": %s},
                    {"index": 0, "embedding": %s}
                  ],
                  "usage": {"total_tokens": 12}
                }
                """.formatted(
                vector(2),
                vector(1)
        );

        server.expect(requestTo(
                        "https://api.openai.com/v1/embeddings"
                ))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(
                        "Authorization",
                        "Bearer test-key"
                ))
                .andRespond(withSuccess(
                        response,
                        MediaType.APPLICATION_JSON
                ));

        var result = client.embed(
                List.of("첫 문단", "두 번째 문단")
        );

        assertEquals(1.0, result.get(0)[0]);
        assertEquals(2.0, result.get(1)[0]);

        server.verify();
    }

    @Test
    void rejectsInvalidDimensions() {
        server.expect(requestTo(
                        "https://api.openai.com/v1/embeddings"
                ))
                .andRespond(withSuccess("""
                        {
                          "model": "text-embedding-3-small",
                          "data": [
                            {"index": 0, "embedding": [1, 2]}
                          ]
                        }
                        """,
                        MediaType.APPLICATION_JSON
                ));

        var error = assertThrows(
                BusinessException.class,
                () -> client.embed(List.of("문단"))
        );

        assertEquals(
                EMBEDDING_FAILED,
                error.getErrorCode()
        );

        server.verify();
    }

    @Test
    void rejectsDuplicateResponseIndex() {
        String response = """
                {
                  "model": "text-embedding-3-small",
                  "data": [
                    {"index": 0, "embedding": %s},
                    {"index": 0, "embedding": %s}
                  ]
                }
                """.formatted(
                vector(1),
                vector(2)
        );

        server.expect(requestTo(
                        "https://api.openai.com/v1/embeddings"
                ))
                .andRespond(withSuccess(
                        response,
                        MediaType.APPLICATION_JSON
                ));

        var error = assertThrows(
                BusinessException.class,
                () -> client.embed(
                        List.of("첫 문단", "둘째 문단")
                )
        );

        assertEquals(
                EMBEDDING_FAILED,
                error.getErrorCode()
        );

        server.verify();
    }

    @Test
    void mapsRateLimitWithoutAutomaticRetry() {
        server.expect(requestTo(
                        "https://api.openai.com/v1/embeddings"
                ))
                .andRespond(withStatus(
                        HttpStatus.TOO_MANY_REQUESTS
                ));

        var error = assertThrows(
                BusinessException.class,
                () -> client.embed(List.of("문단"))
        );

        assertEquals(
                EMBEDDING_RATE_LIMITED,
                error.getErrorCode()
        );

        server.verify();
    }

    @Test
    void missingKeyDoesNotSendRequest() {
        properties.setEmbeddingApiKey("");

        var error = assertThrows(
                BusinessException.class,
                () -> client.embed(List.of("문단"))
        );

        assertEquals(
                EMBEDDING_NOT_CONFIGURED,
                error.getErrorCode()
        );

        server.verify();
    }
}