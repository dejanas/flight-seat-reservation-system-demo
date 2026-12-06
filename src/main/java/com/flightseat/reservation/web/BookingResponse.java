package com.flightseat.reservation.web;

import com.flightseat.reservation.booking.BookingStatus;
import java.time.Instant;

public record BookingResponse(
		Long id,
		Long flightId,
		String passengerName,
		String passengerEmail,
		int seatNumber,
		BookingStatus status,
		Instant holdExpiresAt) {
}
