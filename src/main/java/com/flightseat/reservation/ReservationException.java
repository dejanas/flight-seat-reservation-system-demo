package com.flightseat.reservation;

import org.springframework.http.HttpStatus;

public class ReservationException extends RuntimeException {

	private final HttpStatus status;

	private ReservationException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public static ReservationException notFound(String message) {
		return new ReservationException(HttpStatus.NOT_FOUND, message);
	}

	public static ReservationException conflict(String message) {
		return new ReservationException(HttpStatus.CONFLICT, message);
	}

	public static ReservationException badRequest(String message) {
		return new ReservationException(HttpStatus.BAD_REQUEST, message);
	}

}
