package com.flightseat.reservation.web;

import com.flightseat.reservation.flight.FlightService;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@AllArgsConstructor
public class AdminFlightController {

	private final FlightService flightService;

	@PostMapping("/admin/flights")
	ResponseEntity<FlightResponse> create(@Valid @RequestBody CreateFlightRequest request) {
		FlightResponse flight = flightService.create(request);
		return ResponseEntity.created(URI.create("/flights/" + flight.id())).body(flight);
	}

	@DeleteMapping("/admin/flights/{id}")
	ResponseEntity<Void> delete(@PathVariable long id) {
		flightService.delete(id);
		return ResponseEntity.noContent().build();
	}

}
