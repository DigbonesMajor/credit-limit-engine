package com.limitguard.reservation;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import com.limitguard.decision.CreditRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ReservationRepository {

    private final JdbcClient jdbc;

    ReservationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    UUID hold(UUID decisionId, long customerId, CreditRequest request, Duration holdDuration) {
        return jdbc.sql("""
                        INSERT INTO reservation (decision_id, customer_id, amount, currency, expires_at)
                        VALUES (:decisionId, :customerId, :amount, :currency,
                                clock_timestamp() + make_interval(secs => :holdSeconds))
                        RETURNING id
                        """)
                .param("decisionId", decisionId)
                .param("customerId", customerId)
                .param("amount", request.amount())
                .param("currency", request.currency())
                .param("holdSeconds", holdDuration.toSeconds())
                .query(UUID.class)
                .single();
    }

    boolean confirm(UUID id, long amount) {
        return jdbc.sql("""
                        UPDATE reservation
                        SET status = 'CONFIRMED',
                            confirmed_amount = :amount,
                            closed_at = clock_timestamp()
                        WHERE id = :id AND status = 'HELD' AND expires_at > clock_timestamp()
                        """)
                .param("id", id)
                .param("amount", amount)
                .update() == 1;
    }

    boolean release(UUID id) {
        return jdbc.sql("""
                        UPDATE reservation
                        SET status = 'RELEASED',
                            closed_at = clock_timestamp()
                        WHERE id = :id AND status = 'HELD'
                        """)
                .param("id", id)
                .update() == 1;
    }

    Optional<Reservation> findById(UUID id) {
        return jdbc.sql("""
                        SELECT r.id, r.decision_id, c.external_ref AS customer_ref, r.amount, r.confirmed_amount,
                               r.currency, r.status, r.expires_at, r.closed_at
                        FROM reservation r
                        JOIN customer c ON c.id = r.customer_id
                        WHERE r.id = :id
                        """)
                .param("id", id)
                .query(Reservation.class)
                .optional();
    }
}
