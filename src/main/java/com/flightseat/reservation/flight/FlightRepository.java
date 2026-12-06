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

	@Query("""
			select f from Flight f
			where f.departure > :now
			and (:origin is null or f.originAirport = :origin)
			and (:destination is null or f.destinationAirport = :destination)
			order by f.departure asc
			""")
	List<Flight> findUpcoming(@Param("now") Instant now, @Param("origin") String origin,
			@Param("destination") String destination);

	boolean existsByFlightNumberIgnoreCase(String flightNumber);

}
