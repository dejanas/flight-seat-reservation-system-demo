package com.flightseat.reservation.web;

import com.flightseat.reservation.booking.BookingService;
import com.flightseat.reservation.flight.FlightService;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@AllArgsConstructor
public class FlightController {

	private final FlightService flightService;
	private final BookingService bookingService;

	@GetMapping("/flights")
	List<FlightResponse> list(@RequestParam(required = false) LocalDate date, @RequestParam(required = false) String origin,
			@RequestParam(required = false) String destination) {
		return flightService.list(date, origin, destination);
	}

	@PostMapping("/flights/{id}/bookings")
	ResponseEntity<BookingResponse> book(@PathVariable long id, @Valid @RequestBody CreateBookingRequest request) {
		BookingResponse booking = bookingService.hold(id, request);
		return ResponseEntity.created(URI.create("/bookings/" + booking.id())).body(booking);
	}

}
