package com.flightseat.reservation.flight;

import com.flightseat.reservation.ReservationException;
import com.flightseat.reservation.booking.BookingRepository;
import com.flightseat.reservation.booking.BookingStatus;
import com.flightseat.reservation.booking.SeatOccupancy;
import com.flightseat.reservation.web.CreateFlightRequest;
import com.flightseat.reservation.web.FlightResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@AllArgsConstructor
public class FlightService {

	private final FlightRepository flightRepository;
	private final BookingRepository bookingRepository;
	private final Clock clock;

	@Transactional(readOnly = true)
	public List<FlightResponse> list(LocalDate date, String origin, String destination) {
		Instant now = clock.instant();
		String originCode = normalizeCode(origin);
		String destinationCode = normalizeCode(destination);
		Map<Long, Long> occupiedByFlight = bookingRepository
				.countOccupiedSeatsOnUpcomingFlights(BookingStatus.CONFIRMED, BookingStatus.HELD, now).stream()
				.collect(Collectors.toMap(SeatOccupancy::flightId, SeatOccupancy::occupied));
		return flightRepository.findUpcoming(now, originCode, destinationCode).stream()
				.filter(flight -> date == null || flight.getDeparture().atZone(flight.getOriginZone()).toLocalDate().equals(date))
				.map(flight -> toResponse(flight, occupiedByFlight.getOrDefault(flight.getId(), 0L).intValue()))
				.toList();
	}

	@Transactional(readOnly = true)
	public FlightResponse get(long id) {
		Flight flight = flightRepository.findById(id).orElseThrow(() -> ReservationException.notFound("Flight not found"));
		return toResponse(flight, occupiedSeats(id, clock.instant()).size());
	}

	@Transactional
	public FlightResponse create(CreateFlightRequest request) {
		String flightNumber = flightNumber(request);
		ZoneId originZone = zone(request.originZone());
		if (!request.departure().isAfter(clock.instant())) {
			throw ReservationException.badRequest("Departure must be in the future");
		}
		if (flightRepository.existsByFlightNumberIgnoreCase(flightNumber)) {
			throw ReservationException.conflict("Flight number already exists");
		}
		try {
			Flight flight = flightRepository.saveAndFlush(Flight.builder()
					.flightNumber(flightNumber)
					.originAirport(originAirport(request))
					.originCity(request.originCity().trim())
					.destinationAirport(request.destinationAirport().toUpperCase(Locale.ROOT))
					.destinationCity(request.destinationCity().trim())
					.departure(request.departure())
					.originZone(originZone)
					.seatCapacity(request.seatCapacity())
					.build());
			return toResponse(flight, 0);
		} catch (DataIntegrityViolationException exception) {
			// flight_number is the only unique column besides the id, so a concurrent request inserted the
			// same number after the check above.
			throw ReservationException.conflict("Flight number already exists");
		}
	}

	@Transactional
	public void delete(long id) {
		Flight flight = flightRepository.findByIdForUpdate(id).orElseThrow(() -> ReservationException.notFound("Flight not found"));
		if (!occupiedSeats(id, clock.instant()).isEmpty()) {
			throw ReservationException.conflict("Flight still has a held or confirmed booking");
		}
		bookingRepository.deleteByFlight_Id(id);
		flightRepository.delete(flight);
	}

	private FlightResponse toResponse(Flight flight, int occupied) {
		return new FlightResponse(
				flight.getId(),
				flight.getFlightNumber(),
				flight.getOriginAirport(),
				flight.getOriginCity(),
				flight.getDestinationAirport(),
				flight.getDestinationCity(),
				flight.getDeparture().atZone(flight.getOriginZone()).toOffsetDateTime(),
				flight.getOriginZone().getId(),
				flight.getSeatCapacity(),
				flight.getSeatCapacity() - occupied
			);
	}

	private static String flightNumber(CreateFlightRequest request) {
		return request.flightNumber().trim().toUpperCase(Locale.ROOT);
	}

	private static String originAirport(CreateFlightRequest request) {
		return request.originAirport().toUpperCase(Locale.ROOT);
	}

	private List<Integer> occupiedSeats(long flightId, Instant now) {
		return bookingRepository.findOccupiedSeatNumbers(flightId, BookingStatus.CONFIRMED, BookingStatus.HELD, now);
	}

	private static String normalizeCode(String code) {
		if (code == null || code.isBlank()) {
			return null;
		}
		return code.trim().toUpperCase(Locale.ROOT);
	}

	private static ZoneId zone(String originZone) {
		String id = originZone.trim();
		// Region ids only: fixed offsets such as "+01:00" have no DST rules and give wrong local dates.
		if (!ZoneId.getAvailableZoneIds().contains(id)) {
			throw ReservationException.badRequest("Unknown time zone");
		}
		return ZoneId.of(id);
	}

}
