package com.benly.rag;

import com.benly.auth.jwt.JwtAuthenticationEntryPoint;
import com.benly.auth.jwt.JwtProvider;
import com.benly.global.config.JacksonConfig;
import com.benly.global.config.JwtAccessDeniedHandler;
import com.benly.global.config.SecurityConfig;
import com.benly.global.exception.BusinessException;
import com.benly.rag.controller.RagInterviewController;
import com.benly.rag.dto.RagInterviewDtos.SourcesResponse;
import com.benly.rag.exception.RagExceptionHandler;
import com.benly.rag.model.RagContextStatus;
import com.benly.rag.service.RagInterviewService;
import com.benly.user.entity.UserType;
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

import java.util.List;

import static com.benly.session.exception.SessionErrorCode.SESSION_FORBIDDEN;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringJUnitConfig(RagInterviewControllerTest.Config.class)
@WebAppConfiguration
class RagInterviewControllerTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({
            RagInterviewController.class,
            RagExceptionHandler.class,
            SecurityConfig.class,
            JwtAuthenticationEntryPoint.class,
            JwtAccessDeniedHandler.class,
            JacksonConfig.class
    })
    static class Config {

        @Bean
        RagInterviewService service() {
            return mock(RagInterviewService.class);
        }

        @Bean
        JwtProvider jwtProvider() {
            return mock(JwtProvider.class);
        }
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    RagInterviewService service;

    @Autowired
    JwtProvider jwt;

    private MockMvc mvc;

    @BeforeEach
    void setup() {
        reset(service, jwt);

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
    void companyListIsPublic() throws Exception {
        when(service.companyOptions())
                .thenReturn(List.of());

        mvc.perform(
                        get("/api/v1/rag/companies")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    void sourceListRequiresAuthentication() throws Exception {
        mvc.perform(
                        get("/api/v1/rag/sessions/10/sources")
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(service);
    }

    @Test
    void authenticatedUserIdIsPassedToService() throws Exception {
        when(service.sources(2L, 10L))
                .thenReturn(
                        new SourcesResponse(
                                10L,
                                null,
                                null,
                                RagContextStatus.NOT_REQUESTED,
                                "NOT_SELECTED",
                                null,
                                List.of("CLAUDE"),
                                List.of()
                        )
                );

        mvc.perform(
                        get("/api/v1/rag/sessions/10/sources")
                                .header(
                                        "Authorization",
                                        "Bearer member"
                                )
                )
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.retrievalStatus")
                                .value("NOT_REQUESTED")
                );

        verify(service).sources(2L, 10L);
    }

    @Test
    void forbiddenSourceAccessReturns403() throws Exception {
        when(service.sources(2L, 10L))
                .thenThrow(
                        new BusinessException(
                                SESSION_FORBIDDEN
                        )
                );

        mvc.perform(
                        get("/api/v1/rag/sessions/10/sources")
                                .header(
                                        "Authorization",
                                        "Bearer member"
                                )
                )
                .andExpect(status().isForbidden());
    }
}