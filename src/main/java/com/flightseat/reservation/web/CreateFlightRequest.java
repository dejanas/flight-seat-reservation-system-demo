package com.flightseat.reservation.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CreateFlightRequest(
		@NotBlank String flightNumber,
		@NotBlank @Size(min = 3, max = 3) String originAirport,
		@NotBlank String originCity,
		@NotBlank @Size(min = 3, max = 3) String destinationAirport,
		@NotBlank String destinationCity,
		@NotNull Instant departure,
		@NotBlank String originZone,
		@Min(1) int seatCapacity) {
}
