package com.krasimirkolchev.tradingservice.persistence;

import com.krasimirkolchev.tradingservice.enums.SagaStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface TradeSagaRepository extends JpaRepository<TradeSaga, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<TradeSaga> findTop100BySagaStatusInAndUpdatedAtBefore(List<SagaStatus> sagaStatus, Instant threshold);

    @Query("select t from TradeSaga t where t.sagaStatus = :status")
    List<TradeSaga> findForExecution(@Param("status") SagaStatus sagaStatus);

    @Modifying
    @Query("""
                update TradeSaga t
                set t.sagaStatus = :newStatus,
                    t.updatedAt = CURRENT_TIMESTAMP
                where t.sagaId = :sagaId
                  and t.sagaStatus = :currentStatus
            """)
    int claimExecution(
            @Param("sagaId") String sagaId,
            @Param("currentStatus") SagaStatus currentStatus,
            @Param("newStatus") SagaStatus newStatus);

    Page<TradeSaga> findAllByKeycloakId(String keycloakId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(" SELECT t FROM TradeSaga t WHERE t.sagaId = :sagaId")
    Optional<TradeSaga> findByIdForUpdate(@Param("sagaId") String sagaId);
}
