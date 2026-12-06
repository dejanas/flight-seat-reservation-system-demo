package com.flightseat.reservation.flight;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import lombok.AllArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@AllArgsConstructor
public class FlightSeeder implements ApplicationRunner {

	private final FlightRepository flightRepository;
	private final Clock clock;

	@Override
	public void run(ApplicationArguments args) {
		if (flightRepository.count() > 0) {
			return;
		}
		Instant now = clock.instant();
		flightRepository.save(Flight.builder()
				.flightNumber("FS100")
				.originAirport("DUB")
				.originCity("Dublin")
				.destinationAirport("LHR")
				.destinationCity("London")
				.departure(now.plus(Duration.ofHours(6)))
				.originZone(ZoneId.of("Europe/Dublin"))
				.seatCapacity(4)
				.build());
		flightRepository.save(Flight.builder()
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
