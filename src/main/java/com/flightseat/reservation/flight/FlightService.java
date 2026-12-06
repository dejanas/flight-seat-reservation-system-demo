package com.flightseat.reservation.flight;

import com.flightseat.reservation.ReservationException;
import com.flightseat.reservation.booking.BookingRepository;
import com.flightseat.reservation.booking.BookingStatus;
import com.flightseat.reservation.web.CreateFlightRequest;
import com.flightseat.reservation.web.FlightResponse;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import lombok.AllArgsConstructor;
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
		return flightRepository.findByDepartureAfterOrderByDepartureAsc(now).stream()
				.filter(flight -> originCode == null || flight.getOriginAirport().equals(originCode))
				.filter(flight -> destinationCode == null || flight.getDestinationAirport().equals(destinationCode))
				.filter(flight -> date == null || flight.getDeparture().atZone(flight.getOriginZone()).toLocalDate().equals(date))
				.map(flight -> toResponse(flight, occupiedSeats(flight.getId(), now).size()))
				.toList();
	}

	@Transactional
	public FlightResponse create(CreateFlightRequest request) {
		String flightNumber = flightNumber(request);
		if (flightRepository.existsByFlightNumberIgnoreCase(flightNumber)) {
			throw ReservationException.conflict("Flight number already exists");
		}
		Flight flight = flightRepository.save(Flight.builder()
				.flightNumber(flightNumber)
				.originAirport(originAirport(request))
				.originCity(request.originCity().trim())
				.destinationAirport(request.destinationAirport().toUpperCase(Locale.ROOT))
				.destinationCity(request.destinationCity().trim())
				.departure(request.departure())
				.originZone(zone(request.originZone()))
				.seatCapacity(request.seatCapacity())
				.build());
		return toResponse(flight, 0);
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
		try {
			return ZoneId.of(originZone.trim());
		}
		catch (DateTimeException exception) {
			throw ReservationException.badRequest("Unknown time zone");
		}
	}

}
