package com.reservedbytes.cinema_reservation;

import com.reservedbytes.cinema_reservation.model.*;
import com.reservedbytes.cinema_reservation.repository.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

/** Real H2/JPA persistence check for the C09 legacy-row reconciliation path. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(LegacyDeadlinePersistenceIntegrationTests.TimeConfiguration.class)
class LegacyDeadlinePersistenceIntegrationTests {
    private static final Instant NOW = Instant.parse("2030-06-01T12:00:00Z");
    private static final AtomicReference<Instant> TIME = new AtomicReference<>(NOW);

    @org.springframework.boot.test.context.TestConfiguration
    static class TimeConfiguration {
        @Bean @Primary
        Clock testClock() {
            return new Clock() {
                @Override public ZoneId getZone() { return ZoneOffset.UTC; }
                @Override public Clock withZone(ZoneId zone) { return this; }
                @Override public Instant instant() { return TIME.get(); }
            };
        }
    }

    @Autowired UserRepository users;
    @Autowired ScreeningRepository screenings;
    @Autowired SeatRepository seats;
    @Autowired ReservationRepository reservations;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.reservedbytes.cinema_reservation.service.ExpirationService expiration;

    private User user;
    private Screening screening;
    private Seat seat;

    @BeforeEach
    void setUp() {
        TIME.set(NOW);
        reservations.deleteAll();
        seats.deleteAll();
        screenings.deleteAll();
        users.deleteAll();
        user = users.save(new User());
        screening = screenings.save(new Screening("Movie", "Hall A", NOW.plusSeconds(3600)));
        seat = seats.save(new Seat("Hall A", 1, 1));
    }

    @Test
    void firstLockedReconciliationCommitsExpiryAndReleasesLegacyHold() {
        var reservation = reservations.save(new Reservation(user, screening, Set.of(seat), NOW.minusSeconds(60)));
        jdbc.update("update reservation set status = ?, approval_deadline = null where id = ?",
            ReservationStatus.PENDING_APPROVAL.name(), reservation.getId());
        assertThat(reservations.findAllocatedSeatIds(screening.getId(), ReservationStatus.PENDING_APPROVAL))
            .contains(seat.getId());

        var observedAt = NOW.plusSeconds(10);
        TIME.set(observedAt);
        expiration.expireScreening(screening.getId());

        var persisted = reservations.findById(reservation.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(persisted.getExpiredAt()).isEqualTo(observedAt);
        assertThat(reservations.findAllocatedSeatIds(screening.getId(), ReservationStatus.PENDING_APPROVAL))
            .doesNotContain(seat.getId());
        assertThat(reservations.findActiveSeatIds(screening.getId(), observedAt)).doesNotContain(seat.getId());
    }
}
