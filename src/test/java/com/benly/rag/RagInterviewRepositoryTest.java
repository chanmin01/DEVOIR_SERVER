package com.benly.rag;

import com.benly.global.exception.BusinessException;
import com.benly.rag.model.RagCompany;
import com.benly.rag.model.RagContextStatus;
import com.benly.rag.model.RagJobRole;
import com.benly.rag.repository.RagInterviewRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static com.benly.rag.exception.RagErrorCode.COMPANY_MAPPING_INVALID;
import static com.benly.rag.exception.RagErrorCode.REQUEST_IN_PROGRESS;
import static com.benly.session.exception.SessionErrorCode.SESSION_NOT_READY;
import static org.junit.jupiter.api.Assertions.*;

class RagInterviewRepositoryTest {

    private JdbcTemplate jdbc;
    private TransactionTemplate transactions;
    private RagInterviewRepository repository;

    @BeforeEach
    void setup() {
        var dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:rag-interview-"
                        + UUID.randomUUID()
                        + ";MODE=MySQL"
                        + ";DB_CLOSE_DELAY=-1"
                        + ";LOCK_TIMEOUT=3000",
                "sa",
                ""
        );

        jdbc = new JdbcTemplate(dataSource);

        jdbc.execute("""
                create table companies (
                    id bigint primary key
                )
                """);

        jdbc.execute("""
                create table sessions (
                    id bigint primary key,
                    status varchar(20) not null,
                    deleted_at datetime(6) null
                )
                """);

        new ResourceDatabasePopulator(
                new ClassPathResource(
                        "db/migration/V17__rag_interview_contexts.sql"
                )
        ).execute(dataSource);

        jdbc.update(
                "insert into companies(id) values (1), (2)"
        );

        jdbc.update("""
                insert into sessions(id, status)
                values (10, 'GENERATING')
                """);

        repository =
                new RagInterviewRepository(jdbc);

        transactions = new TransactionTemplate(
                new DataSourceTransactionManager(
                        dataSource
                )
        );
    }

    private <T> T inTx(Supplier<T> action) {
        return transactions.execute(
                status -> action.get()
        );
    }

    private void bind() {
        inTx(() -> {
            repository.bind(
                    10L,
                    1L,
                    RagCompany.NAVER,
                    RagJobRole.BACKEND
            );
            return null;
        });
    }

    @Test
    void bindingIsIdempotentAndCannotChangeCompany() {
        bind();
        bind();

        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from rag_session_contexts",
                        Integer.class
                )
        );

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> inTx(() -> {
                    repository.bind(
                            10L,
                            2L,
                            RagCompany.KAKAO,
                            RagJobRole.BACKEND
                    );
                    return null;
                })
        );

        assertSame(
                COMPANY_MAPPING_INVALID,
                exception.getErrorCode()
        );
    }

    @Test
    void freshPreparationCannotBeClaimedTwice() {
        bind();

        var first =
                inTx(() -> repository.claim(10L));

        assertNotNull(
                first.operationToken()
        );

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> inTx(() ->
                        repository.claim(10L)
                )
        );

        assertSame(
                REQUEST_IN_PROGRESS,
                exception.getErrorCode()
        );
    }

    @Test
    void staleWorkerCannotOverwriteNewWorker() {
        bind();

        var old =
                inTx(() -> repository.claim(10L));

        jdbc.update("""
                update rag_session_contexts
                set started_at = ?
                where session_id = 10
                """,
                LocalDateTime.now(ZoneOffset.UTC)
                        .minusMinutes(3)
        );

        var fresh =
                inTx(() -> repository.claim(10L));

        assertNotEquals(
                old.operationToken(),
                fresh.operationToken()
        );

        assertFalse(
                inTx(() -> repository.complete(
                        10L,
                        old.operationToken(),
                        RagContextStatus.EMPTY,
                        "OLD_RESULT",
                        "[]"
                ))
        );

        assertTrue(
                inTx(() -> repository.complete(
                        10L,
                        fresh.operationToken(),
                        RagContextStatus.EMPTY,
                        "NO_MATCHING_SOURCE",
                        "[]"
                ))
        );

        var stored =
                repository.find(10L).orElseThrow();

        assertEquals(
                RagContextStatus.EMPTY,
                stored.status()
        );

        assertEquals(
                "NO_MATCHING_SOURCE",
                stored.reason()
        );

        assertNull(
                stored.operationToken()
        );
    }

    @Test
    void canceledSessionRejectsLateResult() {
        bind();

        var claim =
                inTx(() -> repository.claim(10L));

        jdbc.update("""
                update sessions
                set status = 'CANCELED'
                where id = 10
                """);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> inTx(() -> repository.complete(
                        10L,
                        claim.operationToken(),
                        RagContextStatus.AVAILABLE,
                        null,
                        "[]"
                ))
        );

        assertSame(
                SESSION_NOT_READY,
                exception.getErrorCode()
        );

        assertEquals(
                RagContextStatus.PREPARING,
                repository.find(10L)
                        .orElseThrow()
                        .status()
        );
    }

    @Test
    void concurrentClaimsHaveOneWinner() throws Exception {
        bind();

        var gate =
                new CountDownLatch(1);

        var pool =
                Executors.newFixedThreadPool(2);

        try {
            var task = (java.util.concurrent.Callable<String>) () -> {
                assertTrue(
                        gate.await(3, TimeUnit.SECONDS)
                );

                try {
                    return inTx(() ->
                            repository.claim(10L)
                    ).operationToken();
                } catch (BusinessException exception) {
                    assertSame(
                            REQUEST_IN_PROGRESS,
                            exception.getErrorCode()
                    );
                    return "BUSY";
                }
            };

            var first =
                    pool.submit(task);

            var second =
                    pool.submit(task);

            gate.countDown();

            List<String> results = List.of(
                    first.get(5, TimeUnit.SECONDS),
                    second.get(5, TimeUnit.SECONDS)
            );

            assertEquals(
                    1L,
                    results.stream()
                            .filter("BUSY"::equals)
                            .count()
            );

            assertEquals(
                    1L,
                    results.stream()
                            .filter(value ->
                                    !"BUSY".equals(value)
                            )
                            .count()
            );
        } finally {
            pool.shutdownNow();
        }
    }
}