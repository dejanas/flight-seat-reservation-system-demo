package com.flightseat.reservation.booking;

import com.flightseat.reservation.ReservationException;
import com.flightseat.reservation.flight.Flight;
import com.flightseat.reservation.flight.FlightRepository;
import com.flightseat.reservation.web.BookingResponse;
import com.flightseat.reservation.web.CreateBookingRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@AllArgsConstructor
public class BookingService {

	static final Duration BOOKING_CUTOFF = Duration.ofMinutes(45);
	static final Duration HOLD_FOR = Duration.ofMinutes(15);

	private final FlightRepository flightRepository;
	private final BookingRepository bookingRepository;
	private final Clock clock;

	@Transactional
	public BookingResponse hold(long flightId, CreateBookingRequest request) {
		Flight flight = flightRepository.findByIdForUpdate(flightId)
			.orElseThrow(() -> ReservationException.notFound("Flight not found"));
		Instant now = clock.instant();
		if (!now.isBefore(flight.getDeparture().minus(BOOKING_CUTOFF))) {
			throw ReservationException.conflict("Bookings close 45 minutes before departure");
		}
		int seatNr = getNextSeatNumber(flight, now);
		Booking booking = bookingRepository.save(Booking.builder()
				.flight(flight)
				.passengerName(request.passengerName().trim())
				.passengerEmail(request.passengerEmail().trim())
				.seatNumber(seatNr)
				.status(BookingStatus.HELD)
				.holdExpiresAt(now.plus(HOLD_FOR))
				.build());
		return toResponse(booking);
	}

	@Transactional(readOnly = true)
	public BookingResponse get(long bookingId) {
		return toResponse(bookingRepository.findById(bookingId)
			.orElseThrow(() -> ReservationException.notFound("Booking not found")));
	}

	@Transactional
	public BookingResponse confirm(long bookingId) {
		Booking booking = lockedBooking(bookingId);
		Instant now = clock.instant();
		if (booking.getStatus() != BookingStatus.HELD) {
			throw ReservationException.conflict("Only a held booking can be confirmed");
		}
		if (!booking.getHoldExpiresAt().isAfter(now)) {
			throw ReservationException.conflict("The hold has expired");
		}
		booking.confirm();
		return toResponse(booking);
	}

	@Transactional
	public void cancel(long bookingId) {
		Booking booking = lockedBooking(bookingId);
		Instant now = clock.instant();
		boolean expiredHold = booking.getStatus() == BookingStatus.HELD && !booking.getHoldExpiresAt().isAfter(now);
		if (expiredHold) {
			// Same answer whether or not the expiry job has swept this row yet.
			throw ReservationException.conflict("The hold has expired");
		}
		if (booking.getStatus() != BookingStatus.HELD && booking.getStatus() != BookingStatus.CONFIRMED) {
			throw ReservationException.conflict("Only a held or confirmed booking can be cancelled");
		}
		if (!now.isBefore(booking.getFlight().getDeparture())) {
			throw ReservationException.conflict("The flight has already departed");
		}
		booking.cancel();
	}

	private Booking lockedBooking(long bookingId) {
		long flightId = bookingRepository.findFlightIdById(bookingId)
				.orElseThrow(() -> ReservationException.notFound("Booking not found"));
		flightRepository.findByIdForUpdate(flightId)
				.orElseThrow(() -> ReservationException.notFound("Flight not found"));
		// Loaded only after the flight lock is held, so this read is already current.
		return bookingRepository.findById(bookingId)
				.orElseThrow(() -> ReservationException.notFound("Booking not found"));
	}

	private int getNextSeatNumber(Flight flight, Instant now) {
		Set<Integer> taken = new HashSet<>(bookingRepository.findOccupiedSeatNumbers(flight.getId(), BookingStatus.CONFIRMED,
				BookingStatus.HELD, now));
		for (int seat = 1; seat <= flight.getSeatCapacity(); seat++) {
			if (!taken.contains(seat)) {
				return seat;
			}
		}
		throw ReservationException.conflict("No seats available");
	}

	private static BookingResponse toResponse(Booking booking) {
		return new BookingResponse(
				booking.getId(),
				booking.getFlight().getId(),
				booking.getPassengerName(),
				booking.getPassengerEmail(),
				booking.getSeatNumber(),
				booking.getStatus(),
				booking.getHoldExpiresAt()
			);
	}

}
