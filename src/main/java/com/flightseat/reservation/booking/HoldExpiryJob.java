package com.flightseat.reservation.booking;

import java.time.Clock;
import lombok.AllArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@AllArgsConstructor
public class HoldExpiryJob {

	private final BookingRepository bookingRepository;
	private final Clock clock;

	@Scheduled(fixedRate = 60_000, initialDelay = 60_000)
	@Transactional
	public void expireDueHolds() {
		bookingRepository.expireDueHolds(BookingStatus.EXPIRED, BookingStatus.HELD, clock.instant());
	}

}
