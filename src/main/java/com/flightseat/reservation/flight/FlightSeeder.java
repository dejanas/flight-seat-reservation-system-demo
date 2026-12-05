package com.flightseat.reservation.flight;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class FlightSeeder implements ApplicationRunner {

	private final FlightRepository flights;

	public FlightSeeder(FlightRepository flights) {
		this.flights = flights;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (flights.count() > 0) {
			return;
		}
		Instant now = Instant.now();
		flights.save(Flight.builder()
				.flightNumber("FS100")
				.originAirport("DUB")
				.originCity("Dublin")
				.destinationAirport("LHR")
				.destinationCity("London")
				.departure(now.plus(Duration.ofHours(6)))
				.originZone(ZoneId.of("Europe/Dublin"))
				.seatCapacity(4)
				.build());
		flights.save(Flight.builder()
				.flightNumber("FS200")
				.originAirport("JFK")
				.originCity("New York")
				.destinationAirport("DUB")
				.destinationCity("Dublin")
				.departure(now.plus(Duration.ofHours(26)))
				.originZone(ZoneId.of("America/New_York"))
				.seatCapacity(6)
				.build());
	}

}
