package com.flightseat.reservation.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record CreateBookingRequest(
		@NotBlank String passengerName,
		@NotBlank @Email String passengerEmail) {
}
