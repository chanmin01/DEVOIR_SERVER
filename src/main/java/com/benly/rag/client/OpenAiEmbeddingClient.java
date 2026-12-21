package com.benly.rag.client;

import com.benly.global.exception.BusinessException;
import com.benly.rag.config.RagProperties;
import com.benly.rag.support.RagVectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.benly.rag.exception.RagErrorCode.*;

@Slf4j
@Component
public class OpenAiEmbeddingClient {

    public static final String MODEL = "text-embedding-3-small";
    public static final int DIMENSIONS = 1536;
    public static final int BATCH_SIZE = 16;

    private static final String API_URL =
            "https://api.openai.com/v1/embeddings";

    private final RagProperties properties;
    private final RestClient client;

    private final JsonMapper mapper = new JsonMapper();

    @Autowired
    public OpenAiEmbeddingClient(RagProperties properties) {
        this(properties, createClient());
    }

    OpenAiEmbeddingClient(
            RagProperties properties,
            RestClient client
    ) {
        this.properties = properties;
        this.client = client;
    }

    private static RestClient createClient() {
        var factory = new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(5000);
        factory.setReadTimeout(30000);

        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    public List<double[]> embed(List<String> input) {
        if (input == null
                || input.isEmpty()
                || input.size() > BATCH_SIZE
                || input.stream().anyMatch(text ->
                text == null
                        || text.isBlank()
                        || text.codePointCount(0, text.length()) > 1200)) {
            throw new BusinessException(INVALID_REQUEST);
        }

        String key = properties.getEmbeddingApiKey();

        if (key == null || key.isBlank()) {
            throw new BusinessException(EMBEDDING_NOT_CONFIGURED);
        }

        long started = System.nanoTime();

        try {
            String response = client.post()
                    .uri(API_URL)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(
                            "Authorization",
                            "Bearer " + key.strip()
                    )
                    .body(Map.of(
                            "model", MODEL,
                            "dimensions", DIMENSIONS,
                            "encoding_format", "float",
                            "input", input
                    ))
                    .retrieve()
                    .body(String.class);

            JsonNode root = mapper.readTree(response);

            if (!MODEL.equals(root.path("model").asText())) {
                throw new IllegalStateException(
                        "Embedding model mismatch"
                );
            }

            JsonNode data = root.path("data");

            if (!data.isArray() || data.size() != input.size()) {
                throw new IllegalStateException(
                        "Embedding count mismatch"
                );
            }

            double[][] ordered = new double[input.size()][];

            for (JsonNode item : data) {
                JsonNode indexNode = item.path("index");

                if (!indexNode.isIntegralNumber()) {
                    throw new IllegalStateException(
                            "Invalid embedding index"
                    );
                }

                int index = indexNode.asInt(-1);

                if (index < 0
                        || index >= ordered.length
                        || ordered[index] != null) {
                    throw new IllegalStateException(
                            "Duplicate embedding index"
                    );
                }

                JsonNode values = item.path("embedding");

                if (!values.isArray()
                        || values.size() != DIMENSIONS) {
                    throw new IllegalStateException(
                            "Embedding dimensions mismatch"
                    );
                }

                double[] vector = new double[DIMENSIONS];

                for (int position = 0;
                     position < DIMENSIONS;
                     position++) {

                    if (!values.get(position).isNumber()) {
                        throw new IllegalStateException(
                                "Non-numeric embedding"
                        );
                    }

                    vector[position] = values.get(position)
                            .asDouble();
                }

                RagVectors.requireValid(vector, DIMENSIONS);
                ordered[index] = vector;
            }

            log.info(
                    "rag_embedding model={} inputs={} totalTokens={} elapsedMs={}",
                    MODEL,
                    input.size(),
                    root.path("usage")
                            .path("total_tokens")
                            .asLong(-1),
                    TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - started
                    )
            );

            return List.copyOf(Arrays.asList(ordered));

        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();

            log.warn(
                    "rag_embedding upstreamStatus={}",
                    status
            );

            throw new BusinessException(
                    status == 429
                            ? EMBEDDING_RATE_LIMITED
                            : EMBEDDING_FAILED
            );

        } catch (RuntimeException exception) {
            log.warn(
                    "rag_embedding failureType={}",
                    exception.getClass().getSimpleName()
            );

            throw new BusinessException(EMBEDDING_FAILED);
        }
    }
}