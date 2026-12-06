package com.flightseat.reservation.web;

import com.flightseat.reservation.booking.BookingService;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@AllArgsConstructor
public class BookingController {

	private final BookingService bookingService;

	@PostMapping("/bookings/{id}/confirm")
	BookingResponse confirm(@PathVariable long id) {
		return bookingService.confirm(id);
	}

	@DeleteMapping("/bookings/{id}")
	ResponseEntity<Void> cancel(@PathVariable long id) {
		bookingService.cancel(id);
		return ResponseEntity.noContent().build();
	}

}
