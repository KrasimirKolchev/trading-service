package com.krasimirkolchev.tradingservice.persistence.dlq;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TradeDlqRepository extends JpaRepository<TradeDlqEvent, String> {
}
