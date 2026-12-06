package com.flightseat.reservation.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CreateFlightRequest(
		@NotBlank @Size(max = 10) String flightNumber,
		@NotBlank @Pattern(regexp = "[A-Za-z]{3}", message = "must be a three-letter airport code") String originAirport,
		@NotBlank @Size(max = 100) String originCity,
		@NotBlank @Pattern(regexp = "[A-Za-z]{3}", message = "must be a three-letter airport code") String destinationAirport,
		@NotBlank @Size(max = 100) String destinationCity,
		@NotNull Instant departure,
		@NotBlank @Size(max = 64) String originZone,
		@Min(1) @Max(CreateFlightRequest.MAX_SEATS) int seatCapacity) {

	public static final int MAX_SEATS = 900;

}
