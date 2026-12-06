package com.flightseat.reservation.flight;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FlightRepository extends JpaRepository<Flight, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select f from Flight f where f.id = :id")
	Optional<Flight> findByIdForUpdate(@Param("id") Long id);

	List<Flight> findByDepartureAfterOrderByDepartureAsc(Instant departure);

	boolean existsByFlightNumberIgnoreCase(String flightNumber);

}
