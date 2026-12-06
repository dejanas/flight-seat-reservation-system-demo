package com.flightseat.reservation.booking;

/** Number of seats currently held or confirmed on one flight. */
public record SeatOccupancy(Long flightId, long occupied) {
}
