package com.flightseat.reservation.web;

import java.time.OffsetDateTime;

public record FlightResponse(
		Long id,
		String flightNumber,
		String originAirport,
		String originCity,
		String destinationAirport,
		String destinationCity,
		OffsetDateTime departure,
		String originZone,
		int seatCapacity,
		int seatsAvailable) {
}
