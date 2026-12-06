package com.flightseat.reservation.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {

	@Query("""
			select b.seatNumber from Booking b
			where b.flight.id = :flightId
			and (b.status = :confirmed or (b.status = :held and b.holdExpiresAt > :now))
			""")
	List<Integer> findOccupiedSeatNumbers(@Param("flightId") Long flightId, @Param("confirmed") BookingStatus confirmed,
			@Param("held") BookingStatus held, @Param("now") Instant now);

	@Query("""
			select new com.flightseat.reservation.booking.SeatOccupancy(b.flight.id, count(b))
			from Booking b
			where b.flight.departure > :now
			and (b.status = :confirmed or (b.status = :held and b.holdExpiresAt > :now))
			group by b.flight.id
			""")
	List<SeatOccupancy> countOccupiedSeatsOnUpcomingFlights(@Param("confirmed") BookingStatus confirmed,
			@Param("held") BookingStatus held, @Param("now") Instant now);

	@Query("select b.flight.id from Booking b where b.id = :id")
	Optional<Long> findFlightIdById(@Param("id") Long id);

	@Modifying(clearAutomatically = true)
	@Query("""
			update Booking b set b.status = :expired
			where b.status = :held and b.holdExpiresAt <= :now
			""")
	void expireDueHolds(@Param("expired") BookingStatus expired, @Param("held") BookingStatus held,
			@Param("now") Instant now);

	void deleteByFlight_Id(Long flightId);

}
