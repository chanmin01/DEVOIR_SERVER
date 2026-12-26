package com.benly.session.controller;

import com.benly.auth.jwt.JwtAuthenticationEntryPoint;
import com.benly.auth.jwt.JwtProvider;
import com.benly.global.config.JacksonConfig;
import com.benly.global.config.JwtAccessDeniedHandler;
import com.benly.global.config.SecurityConfig;
import com.benly.question.service.QuestionGenerationService;
import com.benly.rag.model.RagCompany;
import com.benly.rag.service.RagSessionCreationService;
import com.benly.session.dto.SessionCreateRequest;
import com.benly.session.dto.SessionCreateResponse;
import com.benly.session.service.SessionService;
import com.benly.user.entity.UserType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringJUnitConfig(SessionControllerTest.Config.class)
@WebAppConfiguration
class SessionControllerTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({
            SessionController.class,
            SecurityConfig.class,
            JwtAuthenticationEntryPoint.class,
            JwtAccessDeniedHandler.class,
            JacksonConfig.class
    })
    static class Config {

        @Bean
        SessionService sessionService() {
            return mock(SessionService.class);
        }

        @Bean
        QuestionGenerationService questionGenerationService() {
            return mock(QuestionGenerationService.class);
        }

        @Bean
        RagSessionCreationService creationService() {
            return mock(RagSessionCreationService.class);
        }

        @Bean
        JwtProvider jwtProvider() {
            return mock(JwtProvider.class);
        }
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    RagSessionCreationService creation;

    @Autowired
    QuestionGenerationService generation;

    @Autowired
    JwtProvider jwt;

    private MockMvc mvc;

    @BeforeEach
    void setup() {
        reset(
                creation,
                generation,
                jwt
        );

        when(jwt.isValid("member"))
                .thenReturn(true);

        when(jwt.getUserId("member"))
                .thenReturn(2L);

        when(jwt.getUserType("member"))
                .thenReturn(UserType.MEMBER);

        mvc = webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @Test
    void createsCompanyInterview() throws Exception {
        when(creation.create(
                eq(2L),
                any(SessionCreateRequest.class)
        )).thenReturn(
                SessionCreateResponse.from(
                        101L,
                        "GENERATING"
                )
        );

        mvc.perform(
                        post("/api/v1/sessions")
                                .header(
                                        "Authorization",
                                        "Bearer member"
                                )
                                .contentType("application/json")
                                .content("""
                                        {
                                          "companyType": "SERVICE",
                                          "interviewStage": "TECHNICAL",
                                          "companyCode": "NAVER",
                                          "jobRole": "BACKEND",
                                          "docId": null
                                        }
                                        """)
                )
                .andExpect(status().isCreated())
                .andExpect(
                        jsonPath("$.data.sessionId")
                                .value(101)
                );

        var captor = ArgumentCaptor.forClass(
                SessionCreateRequest.class
        );

        verify(creation).create(
                eq(2L),
                captor.capture()
        );

        assertEquals(
                RagCompany.NAVER,
                captor.getValue().companyCode()
        );

        verify(generation).generate(
                101L,
                null,
                null
        );
    }

    @Test
    void missingRequiredFieldReturns400() throws Exception {
        mvc.perform(
                        post("/api/v1/sessions")
                                .header(
                                        "Authorization",
                                        "Bearer member"
                                )
                                .contentType("application/json")
                                .content("""
                                        {
                                          "interviewStage": "TECHNICAL"
                                        }
                                        """)
                )
                .andExpect(status().isBadRequest());

        verifyNoInteractions(
                creation,
                generation
        );
    }

    @Test
    void missingAuthenticationReturns401() throws Exception {
        mvc.perform(
                        post("/api/v1/sessions")
                                .contentType("application/json")
                                .content("""
                                        {
                                          "companyType": "SERVICE",
                                          "interviewStage": "TECHNICAL"
                                        }
                                        """)
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(
                creation,
                generation
        );
    }
}