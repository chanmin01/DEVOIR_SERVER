package com.benly.rag;

import com.benly.archive.entity.Company;
import com.benly.archive.repository.CompanyRepository;
import com.benly.auth.jwt.JwtAuthenticationEntryPoint;
import com.benly.auth.jwt.JwtProvider;
import com.benly.global.common.KstTime;
import com.benly.global.config.JacksonConfig;
import com.benly.global.config.JwtAccessDeniedHandler;
import com.benly.global.config.SecurityConfig;
import com.benly.rag.client.OpenAiEmbeddingClient;
import com.benly.rag.config.RagProperties;
import com.benly.rag.controller.RagDocumentController;
import com.benly.rag.controller.RagIndexController;
import com.benly.rag.dto.RagDocumentDtos.*;
import com.benly.rag.exception.RagExceptionHandler;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.model.RagSourceType;
import com.benly.rag.repository.RagDocumentRepository;
import com.benly.rag.service.RagAccess;
import com.benly.rag.service.RagDocumentService;
import com.benly.rag.service.RagRetrievalService;
import com.benly.user.entity.User;
import com.benly.user.entity.UserType;
import com.benly.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringJUnitConfig(RagDocumentControllerTest.Config.class)
@WebAppConfiguration
class RagDocumentControllerTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({
            RagDocumentController.class,
            RagIndexController.class,
            RagDocumentService.class,
            RagRetrievalService.class,
            RagAccess.class,
            RagExceptionHandler.class,
            SecurityConfig.class,
            JwtAuthenticationEntryPoint.class,
            JwtAccessDeniedHandler.class,
            JacksonConfig.class
    })
    static class Config {

        @Bean
        RagProperties properties() {
            var properties = new RagProperties();
            properties.setAdminUserIds(
                    Set.of(10L, 12L)
            );
            return properties;
        }

        @Bean
        JwtProvider jwtProvider() {
            return mock(JwtProvider.class);
        }

        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        CompanyRepository companyRepository() {
            return mock(CompanyRepository.class);
        }

        @Bean
        RagDocumentRepository documentRepository() {
            return mock(RagDocumentRepository.class);
        }

        @Bean
        OpenAiEmbeddingClient embeddingClient() {
            return mock(OpenAiEmbeddingClient.class);
        }
    }

    private static final String ROOT =
            "/api/v1/admin/rag/companies/NAVER";

    private static final String DOCUMENTS =
            ROOT + "/documents";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JwtProvider jwt;

    @Autowired
    UserRepository users;

    @Autowired
    CompanyRepository companies;

    @Autowired
    RagDocumentRepository documents;

    @Autowired
    OpenAiEmbeddingClient embeddings;

    private MockMvc mvc;

    @BeforeEach
    void setup() {
        reset(
                jwt,
                users,
                companies,
                documents,
                embeddings
        );

        token("admin", 10L, UserType.MEMBER);
        token("member", 11L, UserType.MEMBER);
        token("guest", 12L, UserType.GUEST);

        when(users.findByIdAndDeletedAtIsNull(10L))
                .thenReturn(Optional.of(
                        User.of("admin", "운영자")
                ));

        when(users.findByIdAndDeletedAtIsNull(11L))
                .thenReturn(Optional.of(
                        User.of("member", "회원")
                ));

        when(users.findByIdAndDeletedAtIsNull(12L))
                .thenReturn(Optional.of(
                        User.createGuest()
                ));

        var company = mock(Company.class);

        when(company.getId()).thenReturn(1L);
        when(company.getName()).thenReturn("네이버");

        when(companies.findByNormalizedName("네이버"))
                .thenReturn(Optional.of(company));

        mvc = webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    private void token(
            String token,
            long userId,
            UserType type
    ) {
        when(jwt.isValid(token)).thenReturn(true);
        when(jwt.getUserId(token)).thenReturn(userId);
        when(jwt.getUserType(token)).thenReturn(type);
    }

    private String body() {
        return """
                {
                  "title": "공식 자료",
                  "sourceUrl": "https://www.navercorp.com/test",
                  "sourceType": "SERVICE",
                  "jobRole": "BACKEND",
                  "content": "%s",
                  "publishedOn": null,
                  "validUntil": "%s"
                }
                """.formatted(
                "서비스의 기능과 이용 흐름을 설명하는 자료입니다. ".repeat(10),
                LocalDate.now(KstTime.KST)
                        .plusDays(90)
        );
    }

    private Document document() {
        return new Document(
                31L,
                1L,
                "공식 자료",
                "https://www.navercorp.com/test",
                RagSourceType.SERVICE,
                "BACKEND",
                "서비스의 기능과 이용 흐름을 설명하는 자료입니다. ".repeat(10),
                null,
                LocalDate.now(KstTime.KST)
                        .plusDays(90)
                        .toString(),
                "REGISTERED",
                true,
                "2026-12-20T15:00:00+09:00"
        );
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mvc.perform(get(DOCUMENTS))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(
                documents,
                embeddings
        );
    }

    @Test
    void rejectsNormalMemberAndGuest() throws Exception {
        for (String token : List.of(
                "member",
                "guest"
        )) {
            mvc.perform(
                            post(DOCUMENTS + "/31/index")
                                    .header(
                                            "Authorization",
                                            "Bearer " + token
                                    )
                    )
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message")
                            .value("RAG 운영 권한이 필요합니다."));
        }

        verifyNoInteractions(
                documents,
                embeddings
        );
    }

    @Test
    void registersOfficialDocument() throws Exception {
        when(documents.register(
                eq(1L),
                any(RegisterRequest.class),
                anyString(),
                anyString()
        )).thenReturn(document());

        mvc.perform(
                        post(DOCUMENTS)
                                .header(
                                        "Authorization",
                                        "Bearer admin"
                                )
                                .contentType("application/json")
                                .content(body())
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(31))
                .andExpect(jsonPath("$.data.status")
                        .value("REGISTERED"));
    }

    @Test
    void rejectsInvalidOfficialDomain() throws Exception {
        String invalid = body().replace(
                "https://www.navercorp.com/test",
                "https://example.com/test"
        );

        mvc.perform(
                        post(DOCUMENTS)
                                .header(
                                        "Authorization",
                                        "Bearer admin"
                                )
                                .contentType("application/json")
                                .content(invalid)
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(documents);
    }

    @Test
    void rejectsMissingFields() throws Exception {
        mvc.perform(
                        post(DOCUMENTS)
                                .header(
                                        "Authorization",
                                        "Bearer admin"
                                )
                                .contentType("application/json")
                                .content("{}")
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(documents);
    }

    @Test
    void emptySearchDoesNotCallEmbedding() throws Exception {
        when(documents.candidateCount(
                1L,
                RagJobRole.BACKEND
        )).thenReturn(0);

        mvc.perform(
                        post(ROOT + "/search")
                                .header(
                                        "Authorization",
                                        "Bearer admin"
                                )
                                .contentType("application/json")
                                .content("""
                                        {
                                          "jobRole": "BACKEND",
                                          "query": "서비스 안정성"
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status")
                        .value("EMPTY"))
                .andExpect(jsonPath("$.data.items")
                        .isEmpty());

        verifyNoInteractions(embeddings);
    }

    @Test
    void indexesRegisteredDocument() throws Exception {
        when(documents.claim(1L, 31L))
                .thenReturn(
                        new RagDocumentRepository.IndexClaim(
                                document(),
                                "operation-token",
                                0
                        )
                );

        double[] vector =
                new double[OpenAiEmbeddingClient.DIMENSIONS];

        vector[0] = 1;

        when(embeddings.embed(anyList()))
                .thenReturn(List.of(vector));

        mvc.perform(
                        post(DOCUMENTS + "/31/index")
                                .header(
                                        "Authorization",
                                        "Bearer admin"
                                )
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status")
                        .value("INDEXED"))
                .andExpect(jsonPath("$.data.chunkCount")
                        .value(1));

        verify(documents).complete(
                eq(1L),
                any(RagDocumentRepository.IndexClaim.class),
                anyList(),
                anyList()
        );
    }
}