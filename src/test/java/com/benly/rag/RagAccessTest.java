package com.benly.rag;

import com.benly.archive.entity.Company;
import com.benly.archive.repository.CompanyRepository;
import com.benly.global.exception.BusinessException;
import com.benly.rag.config.RagProperties;
import com.benly.rag.model.RagCompany;
import com.benly.rag.service.RagAccess;
import com.benly.user.entity.User;
import com.benly.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.benly.rag.exception.RagErrorCode.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RagAccessTest {

    private RagProperties properties;
    private UserRepository users;
    private CompanyRepository companies;
    private RagAccess access;

    @BeforeEach
    void setup() {
        properties = new RagProperties();
        users = mock(UserRepository.class);
        companies = mock(CompanyRepository.class);

        access = new RagAccess(
                properties,
                users,
                companies
        );
    }

    @Test
    void rejectsMissingOrWithdrawnUser() {
        assertEquals(
                USER_UNAVAILABLE,
                assertThrows(
                        BusinessException.class,
                        () -> access.requireAdmin(null)
                ).getErrorCode()
        );

        when(users.findByIdAndDeletedAtIsNull(1L))
                .thenReturn(Optional.empty());

        assertEquals(
                USER_UNAVAILABLE,
                assertThrows(
                        BusinessException.class,
                        () -> access.requireAdmin(1L)
                ).getErrorCode()
        );
    }

    @Test
    void rejectsMemberWithoutPermission() {
        when(users.findByIdAndDeletedAtIsNull(1L))
                .thenReturn(Optional.of(
                        User.of("member", "회원")
                ));

        assertEquals(
                FORBIDDEN,
                assertThrows(
                        BusinessException.class,
                        () -> access.requireAdmin(1L)
                ).getErrorCode()
        );
    }

    @Test
    void rejectsGuestEvenIfConfiguredAsAdmin() {
        properties.setAdminUserIds(Set.of(1L));

        when(users.findByIdAndDeletedAtIsNull(1L))
                .thenReturn(Optional.of(
                        User.createGuest()
                ));

        assertEquals(
                FORBIDDEN,
                assertThrows(
                        BusinessException.class,
                        () -> access.requireAdmin(1L)
                ).getErrorCode()
        );
    }

    @Test
    void acceptsConfiguredActiveMember() {
        properties.setAdminUserIds(Set.of(1L));

        when(users.findByIdAndDeletedAtIsNull(1L))
                .thenReturn(Optional.of(
                        User.of("admin", "운영자")
                ));

        assertDoesNotThrow(() ->
                access.requireAdmin(1L)
        );
    }

    @Test
    void resolvesCompanyWithoutHardcodedId() {
        Company company = Company.ofUser(
                "네이버",
                "네이버"
        );

        when(companies.findByNormalizedName("네이버"))
                .thenReturn(Optional.of(company));

        assertSame(
                company,
                access.requireCompany(RagCompany.NAVER)
        );

        verify(companies, never())
                .findById(anyLong());
    }

    @Test
    void rejectsWrongExplicitMapping() {
        properties.setCompanyIds(
                Map.of("naver", 2L)
        );

        when(companies.findById(2L))
                .thenReturn(Optional.of(
                        Company.ofUser(
                                "삼성전자",
                                "삼성전자"
                        )
                ));

        assertEquals(
                COMPANY_MAPPING_INVALID,
                assertThrows(
                        BusinessException.class,
                        () -> access.requireCompany(
                                RagCompany.NAVER
                        )
                ).getErrorCode()
        );
    }
}